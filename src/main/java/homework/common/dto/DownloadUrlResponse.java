package homework.common.dto;

/** 下載網址（S3 模式下是有時效的 Presigned URL） */
public class DownloadUrlResponse {
    public String downloadUrl;
    public String fileName;
}
