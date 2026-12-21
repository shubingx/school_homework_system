package homework.server.service;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/**
 * 密碼雜湊工具（PBKDF2-HMAC-SHA256，加鹽、慢速）。
 *
 * 為什麼不能只用 SHA-256？SHA-256 很快，顯示卡一秒能算幾十億次，
 * 而且同樣的密碼永遠得到同樣的結果，攻擊者用「彩虹表」一查就知道 1234 是什麼。
 *
 * 這裡的作法：
 *   1. 每個帳號產生一組隨機的「鹽」（salt，16 bytes）→ 同樣的密碼存起來也長得不一樣，彩虹表失效
 *   2. 重複運算 600,000 次（OWASP 建議值）→ 猜一次密碼要花約 0.1～0.5 秒，暴力破解變得非常慢
 *   3. 比對時用 MessageDigest.isEqual（固定時間比較），避免從回應時間猜出答案
 *
 * CSV 裡存的格式（一個欄位，用 $ 分隔）：
 *   pbkdf2_sha256$600000$鹽(Base64)$雜湊值(Base64)
 */
public final class PasswordUtil {
    private static final String PREFIX = "pbkdf2_sha256";
    /** 舊版只存 SHA-256 的資料，升級時先包一層 PBKDF2，之後登入成功再換成新格式 */
    private static final String LEGACY_PREFIX = "pbkdf2_sha256_legacy";
    public static final int DEFAULT_ITERATIONS = 600_000;
    private static final int SALT_BYTES = 16;
    private static final int HASH_BITS = 256;
    private static final SecureRandom RANDOM = new SecureRandom();

    /** 運算次數；只有單元測試會調低以加快速度（存在雜湊字串裡，所以調整不影響舊資料） */
    private static volatile int iterations = DEFAULT_ITERATIONS;

    private PasswordUtil() { }

    /** 產生要存進資料庫的雜湊字串（每次呼叫鹽都不同，所以結果也不同） */
    public static String hash(String password) {
        return encode(PREFIX, iterations, password);
    }

    /** 檢查密碼是否正確 */
    public static boolean verify(String password, String stored) {
        if (stored == null) return false;
        String[] p = stored.split("\\$");
        if (p.length != 4) return false;
        String input;
        if (p[0].equals(PREFIX)) {
            input = password;
        } else if (p[0].equals(LEGACY_PREFIX)) {
            input = sha256Hex(password);
        } else {
            return false;
        }
        try {
            int iter = Integer.parseInt(p[1]);
            byte[] salt = Base64.getDecoder().decode(p[2]);
            byte[] expected = Base64.getDecoder().decode(p[3]);
            byte[] actual = pbkdf2(input, salt, iter, expected.length * 8);
            return MessageDigest.isEqual(expected, actual);
        } catch (IllegalArgumentException e) {
            return false; // 資料格式壞掉就當作密碼錯誤
        }
    }

    /** 這個雜湊是不是該重新計算（舊格式或運算次數太少）？登入成功時順便升級 */
    public static boolean needsRehash(String stored) {
        if (stored == null) return true;
        String[] p = stored.split("\\$");
        if (p.length != 4 || !p[0].equals(PREFIX)) return true;
        try {
            return Integer.parseInt(p[1]) < iterations;
        } catch (NumberFormatException e) {
            return true;
        }
    }

    /** 舊版資料（64 個字元的 SHA-256 十六進位字串）？ */
    public static boolean isLegacySha256(String stored) {
        return stored != null && stored.matches("[0-9a-f]{64}");
    }

    /**
     * 把舊版 SHA-256 雜湊直接升級：不需要知道原本的密碼，
     * 存成 PBKDF2(SHA-256(密碼))。這樣伺服器一啟動，CSV 裡就不再有弱雜湊。
     */
    public static String upgradeLegacy(String sha256Hex) {
        return encode(LEGACY_PREFIX, iterations, sha256Hex);
    }

    /** 給測試用：調整運算次數 */
    public static void setIterationsForTesting(int value) {
        iterations = value;
    }

    // ---------- 內部方法 ----------

    private static String encode(String prefix, int iter, String password) {
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        byte[] hash = pbkdf2(password, salt, iter, HASH_BITS);
        Base64.Encoder b64 = Base64.getEncoder().withoutPadding();
        return prefix + "$" + iter + "$" + b64.encodeToString(salt) + "$" + b64.encodeToString(hash);
    }

    private static byte[] pbkdf2(String password, byte[] salt, int iter, int bits) {
        char[] chars = (password == null ? "" : password).toCharArray();
        PBEKeySpec spec = new PBEKeySpec(chars, salt, iter, bits);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("JDK 不支援 PBKDF2WithHmacSHA256", e);
        } finally {
            spec.clearPassword();
            Arrays.fill(chars, '\0');
        }
    }

    private static String sha256Hex(String password) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((password == null ? "" : password).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
