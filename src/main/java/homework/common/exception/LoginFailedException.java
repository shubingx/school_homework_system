package homework.common.exception;

/** 帳號或密碼錯誤 */
public class LoginFailedException extends SubmissionException {
    public LoginFailedException(String message) {
        super(message);
    }
}
