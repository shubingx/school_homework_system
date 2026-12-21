package homework.server.handler;

import com.sun.net.httpserver.HttpExchange;
import homework.common.dto.ChangePasswordRequest;
import homework.common.dto.LoginRequest;
import homework.common.dto.RegisterRequest;
import homework.server.service.AuthService;

import java.net.InetSocketAddress;
import java.util.Collections;

/**
 * 帳號相關 API：
 *   POST /api/login      登入
 *   POST /api/register   註冊
 *   POST /api/logout     登出（需要 token）
 *   POST /api/password   修改密碼（需要 token）
 */
public class LoginHandler extends BaseHandler {
    /** 伺服器放在 AWS ALB 後面時設成 true，才會從 X-Forwarded-For 讀出使用者真正的 IP */
    private final boolean trustProxy;

    public LoginHandler(AuthService authService, boolean trustProxy) {
        super(authService);
        this.trustProxy = trustProxy;
    }

    @Override
    protected Object route(HttpExchange ex, String method, String[] path) throws Exception {
        if (!method.equals("POST") || path.length != 2) throw methodNotAllowed();
        switch (path[1]) {
            case "login": {
                LoginRequest req = readJson(ex, LoginRequest.class);
                return authService.login(req.id, req.password, clientIp(ex));
            }
            case "register":
                return authService.register(readJson(ex, RegisterRequest.class), clientIp(ex));
            case "logout":
                authService.logout(requireUser(ex));
                return Collections.singletonMap("ok", true);
            case "password": {
                ChangePasswordRequest req = readJson(ex, ChangePasswordRequest.class);
                return authService.changePassword(requireUser(ex), req.oldPassword, req.newPassword, clientIp(ex));
            }
            default:
                throw methodNotAllowed();
        }
    }

    /**
     * 取得使用者的 IP（給暴力破解防護用）。
     * X-Forwarded-For 是使用者自己也能亂填的標頭，所以只有在確定前面有 ALB 時才相信它，
     * 而且只取「最後一個」值（那是 ALB 自己加上去的，使用者無法偽造）。
     */
    private String clientIp(HttpExchange ex) {
        if (trustProxy) {
            String xff = ex.getRequestHeaders().getFirst("X-Forwarded-For");
            if (xff != null && !xff.trim().isEmpty()) {
                String[] parts = xff.split(",");
                return parts[parts.length - 1].trim();
            }
        }
        InetSocketAddress remote = ex.getRemoteAddress();
        return remote == null ? "unknown" : remote.getAddress().getHostAddress();
    }
}
