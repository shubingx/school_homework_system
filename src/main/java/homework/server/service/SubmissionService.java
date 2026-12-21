package homework.server.service;

import homework.common.JsonUtil;
import homework.common.dto.DownloadUrlResponse;
import homework.common.dto.UploadUrlRequest;
import homework.common.dto.UploadUrlResponse;
import homework.common.exception.DeadlinePassedException;
import homework.common.exception.FileTooLargeException;
import homework.common.exception.NotFoundException;
import homework.common.exception.SubmissionException;
import homework.common.exception.UnauthorizedException;
import homework.common.exception.ValidationException;
import homework.common.model.Assignment;
import homework.common.model.AssignmentStatus;
import homework.common.model.Student;
import homework.common.model.Submission;
import homework.common.model.SubmissionStatus;
import homework.common.model.Submittable;
import homework.common.model.Teacher;
import homework.common.model.User;
import homework.server.repository.CsvRepository;
import homework.server.storage.FileStorage;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 繳交的商業邏輯：截止時間、檔案大小、身分權限都在這裡檢查。
 *
 * 繳交流程（大檔案不經過後端，尖峰時後端只處理很小的請求）：
 *   1. requestUpload()：檢查規則，回傳上傳網址 + 簽章過的上傳憑證
 *   2. 前端直接把檔案 PUT 到上傳網址（本機 /files/ 或 S3）
 *   3. confirm()：驗證憑證與檔案確實存在，寫入繳交紀錄
 */
public class SubmissionService implements Submittable<UploadTicket> {
    public static final Duration URL_TTL = Duration.ofMinutes(10);
    /** 申請時準時、但確認時已經超過截止時間多久，就不再算準時（見 statusAtConfirm） */
    public static final Duration CONFIRM_GRACE = Duration.ofMinutes(2);
    static final String GRADED_MESSAGE = "老師已經評分，不能再重交或撤回；如果需要修改，請老師先清除成績";
    private static final String UPLOAD_ID_CHARS = "abcdefghijkmnpqrstuvwxyz23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final CsvRepository repository;
    private final FileStorage storage;
    private final TokenSigner signer;
    private final Clock clock;

    public SubmissionService(CsvRepository repository, FileStorage storage, TokenSigner signer, Clock clock) {
        this.repository = repository;
        this.storage = storage;
        this.signer = signer;
        this.clock = clock;
    }

    /** 步驟 1：學生申請上傳 */
    public UploadUrlResponse requestUpload(Student student, UploadUrlRequest req) throws SubmissionException {
        if (req == null || req.assignmentId == null) throw new SubmissionException("缺少作業編號");
        // 作業、選課、成績三項檢查放在同一次交易裡（每次交易都要排隊拿鎖、讀一遍 CSV，次數越少越好）
        Assignment a = repository.transaction(data -> {
            Assignment found = data.assignments.get(req.assignmentId);
            if (found == null) throw new NotFoundException("找不到作業 " + req.assignmentId);
            if (!data.isEnrolled(found.getCourseId(), student.getId())) {
                throw new UnauthorizedException("你沒有修「" + found.getCourseName() + "」，不能繳交這份作業");
            }
            if (data.grades.containsKey(Submission.key(found.getId(), student.getId()))) {
                throw new ValidationException(GRADED_MESSAGE); // 先擋，免得白白上傳一次
            }
            return found;
        });
        LocalDateTime now = LocalDateTime.now(clock);
        AssignmentStatus status = a.getStatus(now);
        if (status == AssignmentStatus.CLOSED) {
            throw new DeadlinePassedException("「" + a.getTitle() + "」已於 "
                    + homework.common.TimeFormat.minute(a.getDueTime()) + " 截止，不接受遲交");
        }
        if (req.fileSize <= 0) {
            throw new SubmissionException("檔案是空的，請確認後再上傳");
        }
        if (req.fileSize > a.getMaxSizeBytes()) {
            throw new FileTooLargeException(String.format("檔案大小 %.2f MB 超過上限 %d MB",
                    req.fileSize / 1024.0 / 1024.0, a.getMaxSizeMb()));
        }

        UploadTicket t = new UploadTicket();
        t.assignmentId = a.getId();
        t.studentId = student.getId();
        t.fileName = safeFileName(req.fileName);
        // 每次上傳都放在新的子資料夾（隨機編號），就算檔名和上次一樣，也不會在「確認」之前
        // 就把已經正式繳交的舊檔蓋掉；確認成功後才刪除舊檔（見 submit()）
        t.storageKey = "submissions/" + a.getId() + "/" + student.getId() + "/" + uploadId() + "/" + t.fileName;
        t.fileSize = req.fileSize;
        t.issuedAt = now.withNano(0);
        t.status = (status == AssignmentStatus.OPEN) ? SubmissionStatus.ON_TIME : SubmissionStatus.LATE;
        t.expiresAt = clock.instant().plus(URL_TTL).getEpochSecond();

        UploadUrlResponse res = new UploadUrlResponse();
        res.uploadUrl = storage.createUploadUrl(t.storageKey, t.fileSize, URL_TTL);
        res.ticket = signer.sign(JsonUtil.toJson(t));
        return res;
    }

    /** 步驟 3：學生上傳完成，確認後寫入紀錄 */
    public Submission confirm(Student student, String ticketToken) throws SubmissionException {
        UploadTicket t = JsonUtil.fromJson(signer.verify(ticketToken), UploadTicket.class);
        if (clock.instant().getEpochSecond() > t.expiresAt) {
            throw new UnauthorizedException("上傳憑證已過期，請重新上傳");
        }
        return submit(student, findAssignment(t.assignmentId), t);
    }

    /** Submittable 介面：把已上傳的檔案登記為正式繳交 */
    @Override
    public Submission submit(Student student, Assignment assignment, UploadTicket t) throws SubmissionException {
        if (!t.studentId.equals(student.getId()) || !t.assignmentId.equals(assignment.getId())) {
            throw new UnauthorizedException("上傳憑證不屬於你");
        }
        long actual = storage.size(t.storageKey);
        if (actual < 0) throw new SubmissionException("找不到上傳的檔案，請重新上傳");
        if (actual != t.fileSize) throw new SubmissionException("上傳的檔案不完整，請重新上傳");

        LocalDateTime now = LocalDateTime.now(clock).withNano(0);
        String[] oldKey = new String[1]; // 要刪的舊檔：交易裡只記下來，離開鎖之後才刪
        Submission saved = repository.transaction(data -> {
            Assignment a = data.assignments.get(t.assignmentId);
            if (a == null) throw new NotFoundException("作業已被刪除");
            if (data.grades.containsKey(Submission.key(t.assignmentId, t.studentId))) {
                throw new ValidationException(GRADED_MESSAGE); // 申請上傳之後老師才評分的情況
            }
            SubmissionStatus status = statusAtConfirm(a, t.status, now);
            Submission old = data.submissions.get(Submission.key(t.assignmentId, t.studentId));
            if (old != null && !old.getStorageKey().equals(t.storageKey)) {
                oldKey[0] = old.getStorageKey(); // 重新繳交：舊檔等一下再刪
            }
            // 繳交時間記「確認的時間」（檔案真的傳完的時間），不是申請上傳網址的時間
            Submission s = new Submission(t.assignmentId, t.studentId, t.fileName, t.storageKey,
                    t.fileSize, now, status);
            data.submissions.put(s.key(), s);
            data.markSubmissionsChanged();
            return s;
        });
        // CSV 已經寫回成功才刪舊檔。萬一刪檔失敗，只會留下一個沒人用的檔案，
        // 不會出現「紀錄指向不存在的檔案」
        if (oldKey[0] != null) storage.deleteQuietly(oldKey[0]);
        return saved;
    }

    /**
     * 確認時再檢查一次截止時間。
     * 申請網址時是準時的，但確認時已經超過截止時間 CONFIRM_GRACE 以上
     * （例如截止前一刻拿到網址，過了好幾分鐘才傳）：可遲交的作業改記遲交，不可遲交的拒絕。
     * 寬限 2 分鐘是給「截止前就開始上傳、只是網路慢一點」的學生。
     */
    SubmissionStatus statusAtConfirm(Assignment a, SubmissionStatus approved, LocalDateTime now)
            throws DeadlinePassedException {
        if (approved != SubmissionStatus.ON_TIME) return approved;
        LocalDateTime graceEnd = a.getCloseTime().plus(CONFIRM_GRACE);
        if (now.isBefore(graceEnd)) return SubmissionStatus.ON_TIME;
        if (a.isAllowLate()) return SubmissionStatus.LATE;
        throw new DeadlinePassedException("「" + a.getTitle() + "」已於 "
                + homework.common.TimeFormat.minute(a.getDueTime()) + " 截止，檔案在截止後才傳完，不接受遲交");
    }

    /** 撤回繳交：只能在截止前 */
    @Override
    public void withdraw(Student student, Assignment assignment) throws SubmissionException {
        LocalDateTime now = LocalDateTime.now(clock);
        String key = repository.transaction(data -> {
            Assignment a = data.assignments.get(assignment.getId());
            if (a == null) throw new NotFoundException("找不到作業");
            Submission s = data.submissions.get(Submission.key(a.getId(), student.getId()));
            if (s == null) throw new NotFoundException("你尚未繳交這份作業");
            if (a.getStatus(now) != AssignmentStatus.OPEN) {
                throw new DeadlinePassedException("已超過截止時間，不能撤回繳交");
            }
            if (data.grades.containsKey(s.key())) throw new ValidationException(GRADED_MESSAGE);
            data.submissions.remove(s.key());
            data.markSubmissionsChanged();
            return s.getStorageKey();
        });
        storage.deleteQuietly(key); // 紀錄刪掉之後才刪檔（離開鎖，不讓 S3 的網路呼叫卡住別人）
    }

    /** 學生自己的繳交紀錄（新到舊） */
    public List<Submission> mySubmissions(Student student) throws SubmissionException {
        return repository.transaction(data -> {
            List<Submission> list = new ArrayList<>();
            for (Submission s : data.submissions.values()) {
                if (s.getStudentId().equals(student.getId())) list.add(s);
            }
            list.sort(Comparator.comparing(Submission::getSubmittedAt).reversed());
            return list;
        });
    }

    /** 下載網址：學生只能下載自己的檔案，教師只能下載自己作業的檔案 */
    public DownloadUrlResponse downloadUrl(User user, String assignmentId, String studentId)
            throws SubmissionException {
        Submission s = repository.transaction(data -> {
            Assignment a = data.assignments.get(assignmentId);
            if (a == null) throw new NotFoundException("找不到作業");
            if (user instanceof Student && !user.getId().equals(studentId)) {
                throw new UnauthorizedException("只能下載自己繳交的檔案");
            }
            if (user instanceof Teacher) {
                AssignmentService.findOwned(data, (Teacher) user, assignmentId);
            }
            Submission found = data.submissions.get(Submission.key(assignmentId, studentId));
            if (found == null) throw new NotFoundException("沒有繳交紀錄");
            return found;
        });
        DownloadUrlResponse res = new DownloadUrlResponse();
        res.downloadUrl = storage.createDownloadUrl(s.getStorageKey(), s.getFileName(), URL_TTL);
        res.fileName = s.getFileName();
        return res;
    }

    private Assignment findAssignment(String id) throws SubmissionException {
        Assignment a = repository.transaction(data -> data.assignments.get(id));
        if (a == null) throw new NotFoundException("找不到作業 " + id);
        return a;
    }

    /** 8 碼隨機英數字，讓每次上傳的 storageKey 都不同 */
    private static String uploadId() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++) sb.append(UPLOAD_ID_CHARS.charAt(RANDOM.nextInt(UPLOAD_ID_CHARS.length())));
        return sb.toString();
    }

    /** 只留檔名，移除可能造成路徑問題的字元 */
    static String safeFileName(String name) {
        if (name == null) return "file";
        String base = name.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1);
        String cleaned = base.replaceAll("[:*?\"<>|\\p{Cntrl}]", "_").trim();
        if (cleaned.isEmpty() || cleaned.equals(".") || cleaned.equals("..")) return "file";
        return cleaned.length() > 150 ? cleaned.substring(cleaned.length() - 150) : cleaned;
    }
}
