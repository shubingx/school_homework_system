package homework.common.dto;

/** POST /api/login 的請求內容 */
public class LoginRequest {
    public String id;
    public String password;

    public LoginRequest() { }

    public LoginRequest(String id, String password) {
        this.id = id;
        this.password = password;
    }
}
