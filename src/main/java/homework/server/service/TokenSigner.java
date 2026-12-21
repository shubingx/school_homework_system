package homework.server.service;

import homework.common.exception.UnauthorizedException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 用 HMAC-SHA256 簽章產生「無法偽造」的字串憑證（登入 token、上傳憑證、本機檔案網址）。
 * 伺服器不需要把 token 存在記憶體，任何一台 EC2 只要有同一把 TOKEN_SECRET 就能驗證，
 * 所以 Auto Scaling 加開機器時，使用者不會被登出。
 *
 * 格式：base64url(內容) + "." + base64url(簽章)
 */
public class TokenSigner {
    private final byte[] secret;

    public TokenSigner(String secret) {
        if (secret == null || secret.isEmpty()) {
            byte[] random = new byte[32];
            new SecureRandom().nextBytes(random);
            this.secret = random;
        } else {
            this.secret = secret.getBytes(StandardCharsets.UTF_8);
        }
    }

    public String sign(String payload) {
        Base64.Encoder enc = Base64.getUrlEncoder().withoutPadding();
        byte[] body = payload.getBytes(StandardCharsets.UTF_8);
        return enc.encodeToString(body) + "." + enc.encodeToString(hmac(body));
    }

    /** 驗證簽章，成功回傳原本的內容 */
    public String verify(String token) throws UnauthorizedException {
        if (token == null) throw new UnauthorizedException("缺少憑證，請重新登入");
        int dot = token.indexOf('.');
        if (dot < 0) throw new UnauthorizedException("憑證格式錯誤");
        try {
            Base64.Decoder dec = Base64.getUrlDecoder();
            byte[] body = dec.decode(token.substring(0, dot));
            byte[] sig = dec.decode(token.substring(dot + 1));
            if (!MessageDigest.isEqual(sig, hmac(body))) {
                throw new UnauthorizedException("憑證無效，請重新登入");
            }
            return new String(body, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw new UnauthorizedException("憑證格式錯誤");
        }
    }

    private byte[] hmac(byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return mac.doFinal(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
