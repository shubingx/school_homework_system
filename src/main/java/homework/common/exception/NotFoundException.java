package homework.common.exception;

/** 找不到指定的資料（作業、繳交紀錄、檔案） */
public class NotFoundException extends SubmissionException {
    public NotFoundException(String message) {
        super(message);
    }
}
