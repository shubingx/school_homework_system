package homework.server.service;

import homework.common.model.SubmissionStatus;

import java.time.LocalDateTime;

/**
 * 上傳憑證的內容：後端核准上傳時產生，簽章後交給前端，上傳完成時再帶回來。
 * 因為有簽章，前端無法竄改裡面的學號、檔案大小或繳交狀態。
 */
public class UploadTicket {
    public String assignmentId;
    public String studentId;
    public String fileName;
    public String storageKey;
    public long fileSize;
    /** 核准上傳的時間：在截止前核准的就算準時 */
    public LocalDateTime issuedAt;
    public SubmissionStatus status;
    /** 憑證到期時間（epoch 秒） */
    public long expiresAt;
}
