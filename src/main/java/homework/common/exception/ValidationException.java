package homework.common.exception;

/** 使用者輸入的資料不符合規則（例如帳號格式錯誤、密碼太短） */
public class ValidationException extends SubmissionException {
    public ValidationException(String message) {
        super(message);
    }
}
