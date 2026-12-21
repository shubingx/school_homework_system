package homework.common.dto;

/** POST /api/submissions/upload-url：學生要上傳前先跟後端要上傳網址 */
public class UploadUrlRequest {
    public String assignmentId;
    public String fileName;
    public long fileSize;
}
