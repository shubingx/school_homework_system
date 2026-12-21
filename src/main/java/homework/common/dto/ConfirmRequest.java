package homework.common.dto;

/** POST /api/submissions/confirm：檔案上傳完成，請後端寫入繳交紀錄 */
public class ConfirmRequest {
    public String ticket;

    public ConfirmRequest() { }

    public ConfirmRequest(String ticket) {
        this.ticket = ticket;
    }
}
