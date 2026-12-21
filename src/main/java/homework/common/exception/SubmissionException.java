package homework.common.exception;

/** 本系統所有業務例外的父類別，訊息會直接顯示給使用者 */
public class SubmissionException extends Exception {
    public SubmissionException(String message) {
        super(message);
    }

    public SubmissionException(String message, Throwable cause) {
        super(message, cause);
    }
}
