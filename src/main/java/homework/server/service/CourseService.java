package homework.server.service;

import homework.common.AccountRules;
import homework.common.dto.CourseForm;
import homework.common.dto.CourseMember;
import homework.common.dto.CourseView;
import homework.common.dto.EnrollResult;
import homework.common.exception.NotFoundException;
import homework.common.exception.SubmissionException;
import homework.common.exception.UnauthorizedException;
import homework.common.exception.ValidationException;
import homework.common.model.Assignment;
import homework.common.model.Course;
import homework.common.model.Student;
import homework.common.model.Teacher;
import homework.common.model.User;
import homework.server.repository.CsvRepository;
import homework.server.repository.DataSet;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 課程與選課名單：
 *   - 教師建立／改名／刪除課程
 *   - 教師把學生加入課程（一個或一次匯入一整份學號名單）、移出課程
 *   - 教師可以開啟「課程代碼」，學生輸入代碼就能自己加入；不想開放時可以關閉
 */
public class CourseService {
    public static final int NAME_MAX = 40;
    /** 一次最多匯入幾個學號（避免一次送太大的請求） */
    public static final int MAX_IMPORT = 1000;
    /** 課程代碼長度與字元：拿掉容易看錯的 0/O、1/I/L */
    static final int CODE_LENGTH = 6;
    private static final String CODE_CHARS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final CsvRepository repository;
    private final LoginThrottle throttle;

    public CourseService(CsvRepository repository, Clock clock) {
        this.repository = repository;
        this.throttle = new LoginThrottle(clock);
    }

    // ---------- 查詢 ----------

    /** 教師：自己開的課；學生：自己修的課 */
    public List<CourseView> list(User user) throws SubmissionException {
        return repository.transaction(data -> {
            List<CourseView> result = new ArrayList<>();
            Set<String> mine = user instanceof Student ? data.courseIdsOf(user.getId()) : null;
            for (Course c : data.courses.values()) {
                if (user instanceof Teacher && !c.getTeacherId().equals(user.getId())) continue;
                if (user instanceof Student && !mine.contains(c.getId())) continue;
                result.add(toView(data, c, user instanceof Teacher));
            }
            result.sort((x, y) -> x.course.getName().compareTo(y.course.getName()));
            return result;
        });
    }

    /** 課程的學生名單（依學號排序） */
    public List<CourseMember> members(Teacher teacher, String courseId) throws SubmissionException {
        return repository.transaction(data -> {
            Course c = findOwned(data, teacher, courseId);
            List<CourseMember> list = new ArrayList<>();
            for (String sid : data.studentIdsOf(c.getId())) {
                User u = data.users.get(sid);
                if (u == null) continue; // 帳號已不存在
                CourseMember m = new CourseMember();
                m.studentId = u.getId();
                m.studentName = u.getName();
                m.enrolled = true;
                list.add(m);
            }
            list.sort((x, y) -> x.studentId.compareTo(y.studentId));
            return list;
        });
    }

    /** 系統裡所有學生帳號（依學號排序），並標出誰已經在這門課裡，給老師勾選要加入的學生 */
    public List<CourseMember> candidates(Teacher teacher, String courseId) throws SubmissionException {
        return repository.transaction(data -> {
            Course c = findOwned(data, teacher, courseId);
            List<CourseMember> list = new ArrayList<>();
            for (User u : data.users.values()) {
                if (!(u instanceof Student)) continue;
                CourseMember m = new CourseMember();
                m.studentId = u.getId();
                m.studentName = u.getName();
                m.enrolled = data.isEnrolled(c.getId(), u.getId());
                list.add(m);
            }
            list.sort((x, y) -> x.studentId.compareTo(y.studentId));
            return list;
        });
    }

    // ---------- 建立、改名、刪除 ----------

    public Course create(Teacher teacher, CourseForm form) throws SubmissionException {
        String name = checkName(form);
        return repository.transaction(data -> {
            checkDuplicateName(data, teacher, name, null);
            Course c = new Course(nextId(data), name, teacher.getId(), "");
            data.courses.put(c.getId(), c);
            data.markCoursesChanged();
            return c;
        });
    }

    public Course rename(Teacher teacher, String courseId, CourseForm form) throws SubmissionException {
        String name = checkName(form);
        return repository.transaction(data -> {
            Course c = findOwned(data, teacher, courseId);
            checkDuplicateName(data, teacher, name, c.getId());
            c.setName(name);
            data.markCoursesChanged();
            return c;
        });
    }

    /** 刪除課程。課程裡還有作業時不能刪（避免一不小心把學生繳交的檔案全部刪掉） */
    public void delete(Teacher teacher, String courseId) throws SubmissionException {
        repository.transaction(data -> {
            Course c = findOwned(data, teacher, courseId);
            for (Assignment a : data.assignments.values()) {
                if (c.getId().equals(a.getCourseId())) {
                    throw new ValidationException("「" + c.getName() + "」裡還有作業，請先刪除課程裡的作業再刪除課程");
                }
            }
            data.courses.remove(c.getId());
            for (String sid : data.studentIdsOf(c.getId())) {
                data.enrollments.remove(DataSet.enrollKey(c.getId(), sid));
            }
            data.markCoursesChanged();
            data.markEnrollmentsChanged();
            return null;
        });
    }

    // ---------- 教師管理選課名單 ----------

    /**
     * 把學生加入課程。studentIds 可以是一個學號，也可以是匯入的一整份名單；
     * 找不到的學號不會讓整批失敗，而是列在結果裡讓教師知道。
     */
    public EnrollResult addStudents(Teacher teacher, String courseId, List<String> studentIds)
            throws SubmissionException {
        if (studentIds == null || studentIds.isEmpty()) throw new ValidationException("請輸入至少一個學號");
        if (studentIds.size() > MAX_IMPORT) throw new ValidationException("一次最多匯入 " + MAX_IMPORT + " 個學號");
        // 整理格式（去空白、轉大寫）並去掉重複的學號
        Set<String> ids = new LinkedHashSet<>();
        for (String raw : studentIds) {
            String id = AccountRules.normalizeId(raw);
            if (!id.isEmpty()) ids.add(id);
        }
        if (ids.isEmpty()) throw new ValidationException("請輸入至少一個學號");

        return repository.transaction(data -> {
            Course c = findOwned(data, teacher, courseId);
            EnrollResult r = new EnrollResult();
            for (String id : ids) {
                User u = data.users.get(id);
                if (u == null) {
                    r.notFound.add(id);
                } else if (!(u instanceof Student)) {
                    r.notStudent.add(id);
                } else if (data.isEnrolled(c.getId(), id)) {
                    r.alreadyIn.add(id);
                } else {
                    data.enrollments.add(DataSet.enrollKey(c.getId(), id));
                    r.added.add(id);
                }
            }
            if (!r.added.isEmpty()) data.markEnrollmentsChanged();
            return r;
        });
    }

    /** 把學生移出課程（他已繳交的紀錄會保留，只是看不到這門課的作業了） */
    public void removeStudent(Teacher teacher, String courseId, String studentId) throws SubmissionException {
        String id = AccountRules.normalizeId(studentId);
        repository.transaction(data -> {
            Course c = findOwned(data, teacher, courseId);
            if (!data.enrollments.remove(DataSet.enrollKey(c.getId(), id))) {
                throw new NotFoundException(id + " 不在這門課的名單裡");
            }
            data.markEnrollmentsChanged();
            return null;
        });
    }

    // ---------- 課程代碼 ----------

    /** 開啟課程代碼；已經開啟時會換一組新的代碼（舊代碼就不能用了） */
    public Course openJoinCode(Teacher teacher, String courseId) throws SubmissionException {
        return repository.transaction(data -> {
            Course c = findOwned(data, teacher, courseId);
            c.setJoinCode(newUniqueCode(data));
            data.markCoursesChanged();
            return c;
        });
    }

    /** 關閉課程代碼：之後學生就不能自己加入，只能由教師加入 */
    public Course closeJoinCode(Teacher teacher, String courseId) throws SubmissionException {
        return repository.transaction(data -> {
            Course c = findOwned(data, teacher, courseId);
            c.setJoinCode("");
            data.markCoursesChanged();
            return c;
        });
    }

    /** 學生輸入課程代碼加入課程 */
    public CourseView join(Student student, String code) throws SubmissionException {
        String k = code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
        if (k.isEmpty()) throw new ValidationException("請輸入課程代碼");
        throttle.checkJoin(student.getId());
        return repository.transaction(data -> {
            Course found = null;
            for (Course c : data.courses.values()) {
                if (c.isJoinCodeEnabled() && c.getJoinCode().equals(k)) {
                    found = c;
                    break;
                }
            }
            if (found == null) {
                throttle.recordJoinFailure(student.getId());
                throw new NotFoundException("課程代碼不正確，或老師已關閉代碼加入");
            }
            if (data.isEnrolled(found.getId(), student.getId())) {
                throw new ValidationException("你已經在「" + found.getName() + "」裡了");
            }
            data.enrollments.add(DataSet.enrollKey(found.getId(), student.getId()));
            data.markEnrollmentsChanged();
            return toView(data, found, false);
        });
    }

    // ---------- 給其他 service 共用 ----------

    /** 找出課程並確認是這位教師開的 */
    static Course findOwned(DataSet data, Teacher teacher, String courseId) throws SubmissionException {
        Course c = courseId == null ? null : data.courses.get(courseId);
        if (c == null) throw new NotFoundException("找不到課程 " + courseId);
        if (!c.getTeacherId().equals(teacher.getId())) {
            throw new UnauthorizedException("這門課不是你開的，沒有權限");
        }
        return c;
    }

    /** 產生下一個課程編號：C001、C002… */
    public static String nextId(DataSet data) {
        int max = 0;
        for (String id : data.courses.keySet()) {
            try {
                max = Math.max(max, Integer.parseInt(id.substring(1)));
            } catch (NumberFormatException | StringIndexOutOfBoundsException ignored) {
                // 非標準格式的編號就略過
            }
        }
        return String.format("C%03d", max + 1);
    }

    private static CourseView toView(DataSet data, Course c, boolean forTeacher) {
        CourseView v = new CourseView();
        // 學生看不到課程代碼（代碼只由老師決定要給誰）
        v.course = forTeacher ? c : new Course(c.getId(), c.getName(), c.getTeacherId(), null);
        User t = data.users.get(c.getTeacherId());
        v.teacherName = t == null ? c.getTeacherId() : t.getName();
        v.studentCount = data.studentIdsOf(c.getId()).size();
        for (Assignment a : data.assignments.values()) {
            if (c.getId().equals(a.getCourseId())) v.assignmentCount++;
        }
        return v;
    }

    private static String checkName(CourseForm form) throws SubmissionException {
        if (form == null || form.name == null || form.name.trim().isEmpty()) {
            throw new ValidationException("請輸入課程名稱");
        }
        String name = form.name.trim();
        if (name.codePointCount(0, name.length()) > NAME_MAX) {
            throw new ValidationException("課程名稱最多 " + NAME_MAX + " 個字");
        }
        for (char ch : name.toCharArray()) {
            if (Character.isISOControl(ch)) throw new ValidationException("課程名稱不能包含換行等特殊字元");
        }
        return name;
    }

    private static void checkDuplicateName(DataSet data, Teacher teacher, String name, String exceptId)
            throws SubmissionException {
        for (Course c : data.courses.values()) {
            if (c.getTeacherId().equals(teacher.getId()) && c.getName().equals(name)
                    && !c.getId().equals(exceptId)) {
                throw new ValidationException("你已經有一門叫「" + name + "」的課程了");
            }
        }
    }

    private static String newUniqueCode(DataSet data) {
        while (true) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < CODE_LENGTH; i++) {
                sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
            }
            String code = sb.toString();
            boolean used = false;
            for (Course c : data.courses.values()) {
                if (code.equals(c.getJoinCode())) used = true;
            }
            if (!used) return code;
        }
    }
}
