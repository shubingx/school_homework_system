package homework.common.exception;

/** 已超過截止時間且不接受遲交 */
public class DeadlinePassedException extends SubmissionException {
    public DeadlinePassedException(String message) {
        super(message);
    }
}
