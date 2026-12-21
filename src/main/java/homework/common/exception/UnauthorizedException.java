package homework.common.exception;

/** 沒有權限執行此操作（例如教師修改別人的作業） */
public class UnauthorizedException extends SubmissionException {
    public UnauthorizedException(String message) {
        super(message);
    }
}
