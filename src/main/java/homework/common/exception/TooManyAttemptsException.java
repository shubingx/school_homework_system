package homework.common.exception;

/** 短時間內嘗試太多次（例如一直猜密碼），暫時拒絕請求 */
public class TooManyAttemptsException extends SubmissionException {
    public TooManyAttemptsException(String message) {
        super(message);
    }
}
