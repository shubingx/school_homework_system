package homework.common.exception;

/** 檔案儲存（本機或 S3）失敗 */
public class StorageException extends SubmissionException {
    public StorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
