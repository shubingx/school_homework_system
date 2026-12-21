package homework.common.model;

import java.time.LocalDateTime;

/**
 * 一筆繳交紀錄：某位學生對某份作業上傳的檔案。
 * 檔案本身存在 FileStorage，這裡只記錄 storageKey（對應 S3 的 object key）。
 */
public class Submission {
    private final String assignmentId;
    private final String studentId;
    private final String fileName;
    private final String storageKey;
    private final long fileSize;
    private final LocalDateTime submittedAt;
    private final SubmissionStatus status;

    public Submission(String assignmentId, String studentId, String fileName, String storageKey,
                      long fileSize, LocalDateTime submittedAt, SubmissionStatus status) {
        this.assignmentId = assignmentId;
        this.studentId = studentId;
        this.fileName = fileName;
        this.storageKey = storageKey;
        this.fileSize = fileSize;
        this.submittedAt = submittedAt;
        this.status = status;
    }

    public String getAssignmentId() { return assignmentId; }
    public String getStudentId() { return studentId; }
    public String getFileName() { return fileName; }
    public String getStorageKey() { return storageKey; }
    public long getFileSize() { return fileSize; }
    public LocalDateTime getSubmittedAt() { return submittedAt; }
    public SubmissionStatus getStatus() { return status; }

    /** HashMap 用的唯一鍵：一位學生對一份作業只保留最新一筆 */
    public String key() {
        return key(assignmentId, studentId);
    }

    public static String key(String assignmentId, String studentId) {
        return assignmentId + "|" + studentId;
    }
}
