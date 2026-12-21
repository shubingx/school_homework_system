package homework.common.exception;

/** 檔案超過作業設定的大小上限 */
public class FileTooLargeException extends SubmissionException {
    public FileTooLargeException(String message) {
        super(message);
    }
}
