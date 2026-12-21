package homework.common.dto;

/** 學生輸入課程代碼加入課程 */
public class JoinRequest {
    public String code;

    public JoinRequest() { }

    public JoinRequest(String code) {
        this.code = code;
    }
}
