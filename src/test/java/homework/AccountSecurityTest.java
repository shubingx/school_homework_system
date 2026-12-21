package homework;

import homework.client.api.ApiClient;
import homework.common.exception.LoginFailedException;
import homework.common.exception.TooManyAttemptsException;
import homework.common.exception.UnauthorizedException;
import homework.common.exception.ValidationException;
import homework.common.model.Student;
import homework.common.model.Teacher;
import homework.common.model.User;
import homework.server.ServerApp;
import homework.server.ServerConfig;
import homework.server.service.PasswordUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 註冊、登入、密碼儲存與各種攻擊情境的測試 */
class AccountSecurityTest {
    @TempDir
    Path tmp;

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-01T02:00:00Z"), ZoneId.of("Asia/Taipei"));
    private ServerApp server;
    private String baseUrl;

    @BeforeAll
    static void fastHashing() {
        PasswordUtil.setIterationsForTesting(1000);
    }

    private void start(String teacherCode) throws Exception {
        ServerConfig config = new ServerConfig();
        config.port = 0;
        config.dataDir = tmp.resolve("data").toString();
        config.storage = "local";
        config.tokenSecret = "test-secret-test-secret-test-secret";
        config.teacherCode = teacherCode;
        server = new ServerApp(config, clock);
        server.start();
        baseUrl = "http://localhost:" + server.getPort();
    }

    @AfterEach
    void stop() {
        if (server != null) server.stop();
    }

    private ApiClient api() {
        return new ApiClient(baseUrl);
    }

    private String usersCsv() throws Exception {
        return new String(Files.readAllBytes(tmp.resolve("data/users.csv")), StandardCharsets.UTF_8);
    }

    // ---------- 註冊 ----------

    @Test
    void registerCreatesStudentAndCanLogin() throws Exception {
        start(null);
        User u = api().register("s100", "測試同學", "Passw0rd!", null);
        assertInstanceOf(Student.class, u);
        assertEquals("S100", u.getId()); // 帳號統一轉大寫
        assertInstanceOf(Student.class, api().login("S100", "Passw0rd!"));
        assertThrows(LoginFailedException.class, () -> api().login("S100", "wrong-pass1"));
    }

    @Test
    void registerRejectsDuplicateAndBadInput() throws Exception {
        start(null);
        assertThrows(ValidationException.class, () -> api().register("S001", "冒名", "Passw0rd!", null));
        assertThrows(ValidationException.class, () -> api().register("ab", "短帳號", "Passw0rd!", null));
        assertThrows(ValidationException.class, () -> api().register("../T001", "路徑", "Passw0rd!", null));
        assertThrows(ValidationException.class, () -> api().register("S200", "弱密碼", "12345678", null));
        assertThrows(ValidationException.class, () -> api().register("S200", "<html><img src=x>", "Passw0rd!", null));
    }

    @Test
    void teacherRegistrationNeedsCorrectCode() throws Exception {
        start("Secret-Code-42");
        assertThrows(ValidationException.class, () -> api().register("T100", "假老師", "Passw0rd!", "guess"));
        assertInstanceOf(Teacher.class, api().register("T100", "李老師", "Passw0rd!", "Secret-Code-42"));
    }

    @Test
    void teacherRegistrationDisabledWithoutCode() throws Exception {
        start(null);
        assertThrows(ValidationException.class, () -> api().register("T100", "假老師", "Passw0rd!", "anything"));
    }

    @Test
    void nameWithCommaDoesNotBreakCsv() throws Exception {
        start(null);
        api().register("S300", "王,小明", "Passw0rd!", null);
        server.stop();
        start(null); // 重新讀檔
        assertEquals("王,小明", api().login("S300", "Passw0rd!").getName());
    }

    // ---------- 密碼儲存 ----------

    @Test
    void passwordsAreSaltedSlowHashes() throws Exception {
        start(null);
        api().register("S400", "同學甲", "SamePass123", null);
        api().register("S401", "同學乙", "SamePass123", null);
        String csv = usersCsv();
        assertFalse(csv.contains("SamePass123"));
        assertFalse(csv.contains("1234,"));
        List<String> lines = Files.readAllLines(tmp.resolve("data/users.csv"));
        String h1 = null;
        String h2 = null;
        for (String l : lines) {
            if (l.startsWith("S400,")) h1 = l.split(",")[3];
            if (l.startsWith("S401,")) h2 = l.split(",")[3];
        }
        assertTrue(h1.startsWith("pbkdf2_sha256$"));
        assertNotEquals(h1, h2); // 相同密碼，因為鹽不同所以雜湊不同
    }

    @Test
    void legacySha256HashesAreUpgraded() throws Exception {
        Path data = tmp.resolve("data");
        Files.createDirectories(data);
        // 舊版格式：沒有加鹽的 SHA-256("1234")
        Files.write(data.resolve("users.csv"), List.of("id,name,role,passwordHash",
                "S001,陳小明,STUDENT,03ac674216f3e15c761ee1a5e255f067953623c8b388b4459e13f978d7c846f4"));
        start(null);
        String csv = usersCsv();
        assertFalse(csv.contains("03ac674216f3e15c"), "啟動後不應該再有舊的 SHA-256");
        assertTrue(csv.contains("pbkdf2_sha256_legacy$"));
        api().login("S001", "1234"); // 舊密碼照樣能登入
        assertTrue(usersCsv().contains("S001,陳小明,STUDENT,pbkdf2_sha256$")); // 登入後換成新格式
        api().login("S001", "1234");
    }

    @Test
    void passwordUtilBasics() {
        String h = PasswordUtil.hash("abc12345");
        assertTrue(PasswordUtil.verify("abc12345", h));
        assertFalse(PasswordUtil.verify("abc12346", h));
        assertFalse(PasswordUtil.verify("abc12345", "garbage"));
        assertNotEquals(h, PasswordUtil.hash("abc12345"));
        assertTrue(PasswordUtil.needsRehash("pbkdf2_sha256$10$AAAA$AAAA"));
    }

    // ---------- 暴力破解 ----------

    @Test
    void bruteForceLocksAccount() throws Exception {
        start(null);
        for (int i = 0; i < 5; i++) {
            assertThrows(LoginFailedException.class, () -> api().login("S002", "guess"));
        }
        // 第 6 次就算密碼正確也被擋
        assertThrows(TooManyAttemptsException.class, () -> api().login("S002", "1234"));
        // 其他帳號不受影響
        api().login("S003", "1234");
        // 15 分鐘後解鎖
        clock.advance(Duration.ofMinutes(16));
        api().login("S002", "1234");
    }

    @Test
    void unknownAccountGivesSameMessage() throws Exception {
        start(null);
        LoginFailedException a = assertThrows(LoginFailedException.class, () -> api().login("NOBODY", "x"));
        LoginFailedException b = assertThrows(LoginFailedException.class, () -> api().login("S001", "x"));
        assertEquals(a.getMessage(), b.getMessage()); // 不透露帳號是否存在
    }

    // ---------- token ----------

    @Test
    void logoutInvalidatesOtherSessions() throws Exception {
        start(null);
        ApiClient pc1 = api();
        ApiClient pc2 = api();
        pc1.login("S001", "1234");
        pc2.login("S001", "1234");
        pc1.logout();
        assertThrows(UnauthorizedException.class, () -> pc2.listAssignments(null));
        api().login("S001", "1234").getId(); // 重新登入沒問題
    }

    @Test
    void changePasswordFlow() throws Exception {
        start(null);
        ApiClient me = api();
        ApiClient other = api();
        me.login("S001", "1234");
        other.login("S001", "1234");
        assertThrows(ValidationException.class, () -> me.changePassword("wrong", "NewPass123"));
        assertThrows(ValidationException.class, () -> me.changePassword("1234", "short"));
        me.changePassword("1234", "NewPass123");
        me.listAssignments(null); // 自己這個視窗拿到新 token，繼續可以用
        assertThrows(UnauthorizedException.class, () -> other.listAssignments(null));
        assertThrows(LoginFailedException.class, () -> api().login("S001", "1234"));
        api().login("S001", "NewPass123");
    }

    @Test
    void tamperedTokenIsRejected() throws Exception {
        start(null);
        java.net.http.HttpResponse<String> res = java.net.http.HttpClient.newHttpClient().send(
                java.net.http.HttpRequest.newBuilder(java.net.URI.create(baseUrl + "/api/assignments"))
                        .header("Authorization", "Bearer QVVUSHw5OTk5OTk5OTk5fFQwMDF8MA.AAAA").build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        assertEquals(403, res.statusCode());
    }

    // ---------- 匯出 CSV 公式注入 ----------

    @Test
    void exportNeutralizesFormulas() throws Exception {
        start(null);
        ApiClient s = api();
        Student st = (Student) s.login("S001", "1234");
        Path evil = tmp.resolve("=HYPERLINK(evil).zip");
        Files.write(evil, new byte[]{1, 2, 3});
        s.submit(st, s.listAssignments(null).get(0).assignment, evil);
        ApiClient t = api();
        t.login("T001", "1234");
        Path out = tmp.resolve("out.csv");
        t.exportCsv("A001", out);
        String text = new String(Files.readAllBytes(out), StandardCharsets.UTF_8);
        assertTrue(text.contains("'=HYPERLINK(evil).zip"));
    }
}
