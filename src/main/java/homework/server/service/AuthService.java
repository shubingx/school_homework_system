package homework.server.service;

import homework.common.AccountRules;
import homework.common.dto.LoginResponse;
import homework.common.dto.RegisterRequest;
import homework.common.exception.LoginFailedException;
import homework.common.exception.SubmissionException;
import homework.common.exception.UnauthorizedException;
import homework.common.exception.ValidationException;
import homework.common.model.Role;
import homework.common.model.User;
import homework.server.repository.CsvRepository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;

/**
 * 帳號相關的商業邏輯：註冊、登入、登出、改密碼，以及「由 token 找出是誰」。
 *
 * 安全重點（細節寫在各方法的註解）：
 *   - 密碼用 PasswordUtil（PBKDF2 加鹽）存，不存明碼
 *   - 登入失敗一律回「帳號或密碼錯誤」，不透露帳號存不存在
 *   - LoginThrottle 限制猜密碼的次數
 *   - token 有簽章、有期限，登出／改密碼後舊 token 立即失效
 */
public class AuthService {
    private static final Duration TOKEN_TTL = Duration.ofHours(8);
    private static final String LOGIN_FAILED = "帳號或密碼錯誤";

    private final CsvRepository repository;
    private final TokenSigner signer;
    private final Clock clock;
    private final LoginThrottle throttle;
    /** 教師註冊碼；null 代表不開放註冊教師帳號 */
    private final String teacherCode;
    /** 帳號不存在時也拿這個假雜湊算一次，讓「帳號不存在」和「密碼錯」花的時間一樣 */
    private final String dummyHash;

    public AuthService(CsvRepository repository, TokenSigner signer, Clock clock, String teacherCode) {
        this.repository = repository;
        this.signer = signer;
        this.clock = clock;
        this.throttle = new LoginThrottle(clock);
        this.teacherCode = (teacherCode == null || teacherCode.isEmpty()) ? null : teacherCode;
        this.dummyHash = PasswordUtil.hash("dummy-password-for-timing");
    }

    // ---------- 註冊 ----------

    /** 建立新帳號，成功後直接回傳登入結果（不用再登入一次） */
    public LoginResponse register(RegisterRequest req, String clientIp) throws SubmissionException {
        if (req == null) throw new ValidationException("請填寫註冊資料");
        throttle.checkRegister(clientIp);

        // 後端一定要自己檢查一次：前端的檢查可以被繞過（直接用 curl 打 API）
        String err = AccountRules.checkId(req.id);
        if (err == null) err = AccountRules.checkName(req.name);
        if (err == null) err = AccountRules.checkPassword(req.password, req.id);
        if (err != null) throw new ValidationException(err);

        Role role = Role.STUDENT;
        if (req.teacherCode != null && !req.teacherCode.isEmpty()) {
            if (teacherCode == null || !constantTimeEquals(teacherCode, req.teacherCode)) {
                throttle.recordRegister(clientIp); // 猜錯也算一次，避免有人一直猜註冊碼
                throw new ValidationException("教師註冊碼錯誤");
            }
            role = Role.TEACHER;
        }

        String id = AccountRules.normalizeId(req.id);
        String name = req.name.trim();
        String hash = PasswordUtil.hash(req.password); // 慢速運算放在鎖外面，避免卡住其他請求
        Role finalRole = role;
        User user = repository.transaction(data -> {
            if (data.users.containsKey(id)) throw new ValidationException("帳號 " + id + " 已經有人使用");
            User u = User.create(id, name, finalRole, hash);
            data.users.put(id, u);
            data.markUsersChanged();
            return u;
        });
        throttle.recordRegister(clientIp);
        return issueToken(user);
    }

    // ---------- 登入 ----------

    public LoginResponse login(String id, String password, String clientIp) throws SubmissionException {
        if (id == null || id.trim().isEmpty()) throw new LoginFailedException("請輸入帳號");
        if (password == null || password.isEmpty()) throw new LoginFailedException("請輸入密碼");
        String userId = AccountRules.normalizeId(id);
        throttle.checkLogin(userId, clientIp);

        User user = AccountRules.checkId(userId) == null
                ? repository.transaction(data -> data.users.get(userId)) : null;
        // 密碼長度超過上限就不計算（避免有人送超長密碼拖慢伺服器）
        boolean tooLong = password.length() > AccountRules.PASSWORD_MAX * 4;
        boolean ok;
        if (user == null || tooLong) {
            PasswordUtil.verify("x", dummyHash); // 花一樣的時間，不讓人從速度判斷帳號存不存在
            ok = false;
        } else {
            ok = PasswordUtil.verify(password, user.getPasswordHash());
        }
        if (!ok) {
            throttle.recordLoginFailure(userId, clientIp);
            throw new LoginFailedException(LOGIN_FAILED);
        }
        throttle.recordLoginSuccess(userId, clientIp);

        // 舊格式的雜湊：登入成功時順便升級成新格式
        if (PasswordUtil.needsRehash(user.getPasswordHash())) {
            String newHash = PasswordUtil.hash(password);
            String oldHash = user.getPasswordHash();
            repository.transaction(data -> {
                User u = data.users.get(userId);
                if (u != null && oldHash.equals(u.getPasswordHash())) {
                    u.setPasswordHash(newHash);
                    data.markUsersChanged();
                }
                return null;
            });
        }
        return issueToken(user);
    }

    // ---------- 登出、改密碼 ----------

    /** 登出：版本號 +1，這個帳號目前所有的 token 都會失效 */
    public void logout(User user) throws SubmissionException {
        repository.transaction(data -> {
            User u = data.users.get(user.getId());
            if (u != null) {
                u.setSessionVersion(u.getSessionVersion() + 1);
                data.markUsersChanged();
            }
            return null;
        });
    }

    /** 改密碼：要先輸入舊密碼；改完後其他裝置的登入會被登出，回傳新的 token 給目前這個視窗用 */
    public LoginResponse changePassword(User user, String oldPassword, String newPassword, String clientIp)
            throws SubmissionException {
        throttle.checkLogin(user.getId(), clientIp);
        if (oldPassword == null || !PasswordUtil.verify(oldPassword, user.getPasswordHash())) {
            throttle.recordLoginFailure(user.getId(), clientIp);
            throw new ValidationException("目前的密碼不正確");
        }
        String err = AccountRules.checkPassword(newPassword, user.getId());
        if (err != null) throw new ValidationException(err);
        if (newPassword.equals(oldPassword)) throw new ValidationException("新密碼不能和舊密碼相同");

        String newHash = PasswordUtil.hash(newPassword);
        User updated = repository.transaction(data -> {
            User u = data.users.get(user.getId());
            if (u == null) throw new UnauthorizedException("帳號不存在，請重新登入");
            u.setPasswordHash(newHash);
            u.setSessionVersion(u.getSessionVersion() + 1);
            data.markUsersChanged();
            return u;
        });
        return issueToken(updated);
    }

    // ---------- token ----------

    /** 由 token 找出登入的使用者（Student 或 Teacher） */
    public User authenticate(String token) throws SubmissionException {
        // 格式：AUTH|到期時間|帳號|版本號
        String[] p = signer.verify(token).split("\\|", -1);
        if (p.length != 4 || !p[0].equals("AUTH")) {
            throw new UnauthorizedException("憑證無效，請重新登入");
        }
        long exp;
        int version;
        try {
            exp = Long.parseLong(p[1]);
            version = Integer.parseInt(p[3]);
        } catch (NumberFormatException e) {
            throw new UnauthorizedException("憑證無效，請重新登入");
        }
        if (clock.instant().getEpochSecond() > exp) {
            throw new UnauthorizedException("登入已逾時，請重新登入");
        }
        User user = repository.transaction(data -> data.users.get(p[2]));
        if (user == null) {
            throw new UnauthorizedException("帳號不存在，請重新登入");
        }
        if (user.getSessionVersion() != version) {
            throw new UnauthorizedException("你已經登出或修改過密碼，請重新登入");
        }
        return user;
    }

    private LoginResponse issueToken(User user) {
        long exp = clock.instant().plus(TOKEN_TTL).getEpochSecond();
        LoginResponse res = new LoginResponse();
        res.token = signer.sign("AUTH|" + exp + "|" + user.getId() + "|" + user.getSessionVersion());
        res.id = user.getId();
        res.name = user.getName();
        res.role = user.getRole();
        return res;
    }

    private static boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
