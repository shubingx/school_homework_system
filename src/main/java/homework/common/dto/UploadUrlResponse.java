package homework.common.dto;

/**
 * 後端核准上傳後的回應。
 * uploadUrl：用 HTTP PUT 把檔案傳到這個網址（S3 模式下是 Presigned URL，前端不需要任何 AWS 金鑰）
 * ticket：上傳完成後呼叫 /api/submissions/confirm 時要帶回來的憑證（後端簽章過，無法竄改）
 */
public class UploadUrlResponse {
    public String uploadUrl;
    public String ticket;
}
