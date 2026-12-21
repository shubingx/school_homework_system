package homework.server.service;

import homework.common.TimeFormat;
import homework.common.dto.AssignmentForm;
import homework.common.dto.AssignmentView;
import homework.common.dto.RosterEntry;
import homework.common.exception.NotFoundException;
import homework.common.exception.SubmissionException;
import homework.common.exception.UnauthorizedException;
import homework.common.model.Assignment;
import homework.common.model.Course;
import homework.common.model.Student;
import homework.common.model.Submission;
import homework.common.model.Teacher;
import homework.common.model.User;
import homework.server.repository.CsvRepository;
import homework.server.repository.CsvUtil;
import homework.server.repository.DataSet;
import homework.server.storage.FileStorage;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 作業的建立、修改、刪除、查詢，以及教師的繳交名單。作業一定掛在某一門課程底下。 */
public class AssignmentService {
    private final CsvRepository repository;
    private final FileStorage storage;
    private final Clock clock;

    public AssignmentService(CsvRepository repository, FileStorage storage, Clock clock) {
        this.repository = repository;
        this.storage = storage;
        this.clock = clock;
    }

    /**
     * 作業列表（依截止時間排序），可用關鍵字搜尋標題、課程、說明，也可以只看某一門課（courseId）。
     * 學生只看到自己有修的課的作業與自己的繳交狀況；教師只看到自己建立的作業與繳交人數。
     */
    public List<AssignmentView> list(User user, String keyword, String courseId) throws SubmissionException {
        LocalDateTime now = LocalDateTime.now(clock);
        String k = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        String onlyCourse = courseId == null || courseId.trim().isEmpty() ? null : courseId.trim();
        return repository.transaction(data -> {
            List<Assignment> sorted = new ArrayList<>(data.assignments.values());
            Collections.sort(sorted);
            Set<String> myCourses = user instanceof Student ? data.courseIdsOf(user.getId()) : null;
            List<AssignmentView> result = new ArrayList<>();
            for (Assignment a : sorted) {
                if (user instanceof Teacher && !a.getTeacherId().equals(user.getId())) continue;
                if (user instanceof Student && !myCourses.contains(a.getCourseId())) continue;
                if (onlyCourse != null && !onlyCourse.equals(a.getCourseId())) continue;
                if (!k.isEmpty() && !matches(a, k)) continue;
                AssignmentView v = new AssignmentView();
                v.assignment = a;
                v.status = a.getStatus(now);
                if (user instanceof Student) {
                    v.mySubmission = data.submissions.get(Submission.key(a.getId(), user.getId()));
                    v.myGrade = data.grades.get(Submission.key(a.getId(), user.getId()));
                } else {
                    List<String> students = data.studentIdsOf(a.getCourseId());
                    v.submittedCount = countSubmissions(data, a.getId(), students);
                    v.studentCount = students.size();
                    v.gradedCount = countGrades(data, a.getId(), students);
                }
                result.add(v);
            }
            return result;
        });
    }

    public Assignment create(Teacher teacher, AssignmentForm form) throws SubmissionException {
        validate(form);
        return repository.transaction(data -> {
            Course c = CourseService.findOwned(data, teacher, form.courseId); // 只能發布到自己開的課
            Assignment a = new Assignment(nextId(data), form.title.trim(), c.getId(),
                    form.description == null ? "" : form.description.trim(),
                    form.dueTime.withSecond(0).withNano(0), form.maxSizeMb, form.allowLate, teacher.getId());
            a.setCourseName(c.getName());
            data.assignments.put(a.getId(), a);
            data.markAssignmentsChanged();
            return a;
        });
    }

    public Assignment update(Teacher teacher, String id, AssignmentForm form) throws SubmissionException {
        validate(form);
        return repository.transaction(data -> {
            Assignment a = findOwned(data, teacher, id);
            Course c = CourseService.findOwned(data, teacher, form.courseId);
            a.setTitle(form.title.trim());
            a.setCourseId(c.getId());
            a.setCourseName(c.getName());
            a.setDescription(form.description == null ? "" : form.description.trim());
            a.setDueTime(form.dueTime.withSecond(0).withNano(0));
            a.setMaxSizeMb(form.maxSizeMb);
            a.setAllowLate(form.allowLate);
            data.markAssignmentsChanged();
            return a;
        });
    }

    /** 刪除作業，連同所有繳交紀錄、檔案與成績 */
    public void delete(Teacher teacher, String id) throws SubmissionException {
        // 交易裡只把紀錄刪掉、記下要刪的檔案；S3 的刪除等 CSV 寫回、離開鎖之後才做。
        // 這樣刪 500 份檔案時不會一直佔著鎖讓全系統排隊，刪檔失敗也只會留下沒人用的檔案
        List<String> keys = repository.transaction(data -> {
            Assignment a = findOwned(data, teacher, id);
            List<Submission> toRemove = new ArrayList<>();
            for (Submission s : data.submissions.values()) {
                if (s.getAssignmentId().equals(a.getId())) toRemove.add(s);
            }
            List<String> storageKeys = new ArrayList<>();
            for (Submission s : toRemove) {
                storageKeys.add(s.getStorageKey());
                data.submissions.remove(s.key());
            }
            data.grades.values().removeIf(g -> g.getAssignmentId().equals(a.getId()));
            data.assignments.remove(a.getId());
            data.markAssignmentsChanged();
            data.markSubmissionsChanged();
            data.markGradesChanged();
            return storageKeys;
        });
        for (String key : keys) storage.deleteQuietly(key);
    }

    /** 繳交名單：列出這門課的所有學生，未繳交的 submission 為 null */
    public List<RosterEntry> roster(Teacher teacher, String id) throws SubmissionException {
        return repository.transaction(data -> {
            Assignment a = findOwned(data, teacher, id);
            List<RosterEntry> list = new ArrayList<>();
            for (String sid : data.studentIdsOf(a.getCourseId())) {
                User u = data.users.get(sid);
                if (!(u instanceof Student)) continue;
                RosterEntry e = new RosterEntry();
                e.studentId = u.getId();
                e.studentName = u.getName();
                e.submission = data.submissions.get(Submission.key(a.getId(), u.getId()));
                e.grade = data.grades.get(Submission.key(a.getId(), u.getId()));
                list.add(e);
            }
            list.sort((x, y) -> x.studentId.compareTo(y.studentId));
            return list;
        });
    }

    /** 匯出繳交名單 CSV 文字（開頭加 BOM，Excel 開啟中文才不會亂碼） */
    public String exportCsv(Teacher teacher, String id) throws SubmissionException {
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(CsvUtil.joinForSpreadsheet("學號", "姓名", "狀態", "檔名", "大小(KB)", "繳交時間", "分數", "評語"))
                .append("\r\n");
        for (RosterEntry e : roster(teacher, id)) {
            Submission s = e.submission;
            String score = e.grade == null ? "" : String.valueOf(e.grade.getScore());
            String comment = e.grade == null ? "" : e.grade.getComment();
            if (s == null) {
                sb.append(CsvUtil.joinForSpreadsheet(e.studentId, e.studentName, "未繳交", "", "", "", score, comment));
            } else {
                sb.append(CsvUtil.joinForSpreadsheet(e.studentId, e.studentName, s.getStatus().getLabel(), s.getFileName(),
                        String.valueOf((s.getFileSize() + 1023) / 1024), TimeFormat.second(s.getSubmittedAt()),
                        score, comment));
            }
            sb.append("\r\n");
        }
        return sb.toString();
    }

    static Assignment findOwned(DataSet data, Teacher teacher, String id) throws SubmissionException {
        Assignment a = data.assignments.get(id);
        if (a == null) throw new NotFoundException("找不到作業 " + id);
        if (!a.getTeacherId().equals(teacher.getId())) {
            throw new UnauthorizedException("這份作業不是你建立的，沒有權限");
        }
        return a;
    }

    private static boolean matches(Assignment a, String k) {
        return a.getTitle().toLowerCase(Locale.ROOT).contains(k)
                || a.getCourseName().toLowerCase(Locale.ROOT).contains(k)
                || a.getDescription().toLowerCase(Locale.ROOT).contains(k);
    }

    /** 這門課的學生中，有幾位繳交了（已被移出課程的學生不算） */
    private static int countSubmissions(DataSet data, String assignmentId, List<String> students) {
        int n = 0;
        for (String sid : students) {
            if (data.submissions.containsKey(Submission.key(assignmentId, sid))) n++;
        }
        return n;
    }

    /** 這門課的學生中，有幾位已經評分 */
    private static int countGrades(DataSet data, String assignmentId, List<String> students) {
        int n = 0;
        for (String sid : students) {
            if (data.grades.containsKey(Submission.key(assignmentId, sid))) n++;
        }
        return n;
    }

    private static void validate(AssignmentForm f) throws SubmissionException {
        if (f == null) throw new SubmissionException("缺少作業資料");
        if (f.title == null || f.title.trim().isEmpty()) throw new SubmissionException("請輸入作業標題");
        if (f.courseId == null || f.courseId.trim().isEmpty()) throw new SubmissionException("請選擇要發布到哪一門課程");
        if (f.dueTime == null) throw new SubmissionException("請輸入截止時間");
        if (f.maxSizeMb < 1 || f.maxSizeMb > 1024) throw new SubmissionException("檔案大小上限需介於 1～1024 MB");
    }

    /** 產生下一個作業編號：A001、A002… */
    private static String nextId(DataSet data) {
        int max = 0;
        for (String id : data.assignments.keySet()) {
            try {
                max = Math.max(max, Integer.parseInt(id.substring(1)));
            } catch (NumberFormatException | StringIndexOutOfBoundsException ignored) {
                // 非標準格式的編號就略過
            }
        }
        return String.format("A%03d", max + 1);
    }
}
