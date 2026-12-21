package homework.common.dto;

import homework.common.model.Role;

/** 登入成功的回應：token 之後每個請求都要放在 Authorization 標頭 */
public class LoginResponse {
    public String token;
    public String id;
    public String name;
    public Role role;
}
