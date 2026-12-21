package homework;

import homework.client.api.ApiClient;
import homework.common.dto.AssignmentForm;
import homework.common.dto.AssignmentView;
import homework.common.dto.RosterEntry;
import homework.common.exception.DeadlinePassedException;
import homework.common.exception.FileTooLargeException;
import homework.common.exception.LoginFailedException;
import homework.common.exception.UnauthorizedException;
import homework.common.model.Assignment;
import homework.common.model.Student;
import homework.common.model.Submission;
import homework.common.model.SubmissionStatus;
import homework.common.model.Teacher;
import homework.server.ServerApp;
import homework.server.ServerConfig;
import homework.server.service.PasswordUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 啟動真正的 HttpServer，用前端的 ApiClient 走完整流程 */
class SystemIntegrationTest {
    @TempDir
    Path tmp;

    private MutableClock clock;
    private ServerApp server;
    private String baseUrl;
    private Path dataDir;

    @BeforeAll
    static void fastHashing() {
        // 正式環境 60 萬次；測試時調低，不然每個測試都要等好幾秒（雜湊格式和流程完全一樣）
        PasswordUtil.setIterationsForTesting(1000);
    }

    @BeforeEach
    void start() throws Exception {
        clock = new MutableClock(Instant.parse("2026-12-01T02:00:00Z"), ZoneId.of("Asia/Taipei"));
        dataDir = tmp.resolve("data");
        startServer();
    }

    private void startServer() throws Exception {
        ServerConfig config = new ServerConfig();
        config.port = baseUrl == null ? 0 : server.getPort(); // 第一次用隨機連接埠，重啟時沿用
        config.dataDir = dataDir.toString();
        config.storage = "local"; // 測試不連 AWS，用本機資料夾模擬 S3
        config.tokenSecret = "test-secret";
        server = new ServerApp(config, clock);
        server.start();
        if (baseUrl == null) baseUrl = "http://localhost:" + server.getPort();
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    private ApiClient login(String id) throws Exception {
        ApiClient api = new ApiClient(baseUrl);
        api.login(id, "1234");
        return api;
    }

    private Path file(String name, int bytes) throws Exception {
        Path p = tmp.resolve(name);
        byte[] data = new byte[bytes];
        for (int i = 0; i < bytes; i++) data[i] = (byte) (i % 251);
        Files.write(p, data);
        return p;
    }

    private Assignment firstAssignment(ApiClient api) throws Exception {
        return api.listAssignments(null).get(0).assignment;
    }

    @Test
    void loginRejectsWrongPassword() {
        ApiClient api = new ApiClient(baseUrl);
        assertThrows(LoginFailedException.class, () -> api.login("S001", "wrong"));
    }

    @Test
    void loginReturnsCorrectSubclass() throws Exception {
        assertInstanceOf(Student.class, new ApiClient(baseUrl).login("s001", "1234")); // 帳號不分大小寫
        assertInstanceOf(Teacher.class, new ApiClient(baseUrl).login("T001", "1234"));
    }

    @Test
    void fullSubmitFlowAndTeacherViews() throws Exception {
        ApiClient student = login("S001");
        List<AssignmentView> list = student.listAssignments(null);
        assertEquals(1, list.size());
        assertEquals("作業一：Java 物件導向練習", list.get(0).assignment.getTitle());
        assertNull(list.get(0).mySubmission);

        Path f = file("hw1, 陳小明.zip", 5000);
        Submission s = student.submit((Student) student.getCurrentUser(), list.get(0).assignment, f);
        assertEquals(SubmissionStatus.ON_TIME, s.getStatus());
        assertEquals(5000, s.getFileSize());
        assertNotNull(student.listAssignments(null).get(0).mySubmission);
        assertEquals(1, student.mySubmissions().size());

        ApiClient teacher = login("T001");
        AssignmentView tv = teacher.listAssignments(null).get(0);
        assertEquals(1, tv.submittedCount);
        assertEquals(3, tv.studentCount);
        List<RosterEntry> roster = teacher.roster("A001");
        assertEquals(3, roster.size());
        assertNotNull(roster.get(0).submission);
        assertNull(roster.get(1).submission);

        Path downloaded = tmp.resolve("dl.zip");
        teacher.download("A001", "S001", downloaded);
        assertArrayEquals(Files.readAllBytes(f), Files.readAllBytes(downloaded));

        Path csv = tmp.resolve("export.csv");
        teacher.exportCsv("A001", csv);
        String text = new String(Files.readAllBytes(csv), StandardCharsets.UTF_8);
        assertTrue(text.contains("陳小明"));
        assertTrue(text.contains("準時"));
        assertTrue(text.contains("未繳交"));
        assertTrue(text.contains("\"hw1, 陳小明.zip\""));
    }

    @Test
    void rejectsTooLargeFile() throws Exception {
        ApiClient teacher = login("T001");
        AssignmentForm form = form("小作業", 1, false, LocalDateTime.now(clock).plusDays(1));
        Assignment a = teacher.createAssignment(form);
        ApiClient student = login("S002");
        Student st = (Student) student.getCurrentUser();
        assertThrows(FileTooLargeException.class, () -> student.submit(st, a, file("big.bin", 1024 * 1024 + 1)));
        assertEquals(SubmissionStatus.ON_TIME, student.submit(st, a, file("ok.bin", 1024 * 1024)).getStatus());
    }

    @Test
    void deadlineRules() throws Exception {
        ApiClient student = login("S001");
        Student st = (Student) student.getCurrentUser();
        Assignment a = firstAssignment(student);
        student.submit(st, a, file("a.zip", 100));

        clock.advance(Duration.ofDays(30)); // 超過截止時間（登入 token 也過期了）
        assertThrows(UnauthorizedException.class, () -> student.mySubmissions());
        ApiClient again = login("S001");
        assertThrows(DeadlinePassedException.class, () -> again.submit(st, a, file("b.zip", 100)));
        assertThrows(DeadlinePassedException.class, () -> again.withdraw(st, a));
    }

    @Test
    void lateSubmissionWhenAllowed() throws Exception {
        ApiClient teacher = login("T001");
        Assignment a = teacher.createAssignment(form("可遲交", 5, true, LocalDateTime.now(clock).plusHours(1)));
        clock.advance(Duration.ofHours(2));
        ApiClient student = login("S003");
        Submission s = student.submit((Student) student.getCurrentUser(), a, file("late.txt", 10));
        assertEquals(SubmissionStatus.LATE, s.getStatus());
    }

    @Test
    void resubmitReplacesOldFileAndWithdrawDeletes() throws Exception {
        ApiClient student = login("S001");
        Student st = (Student) student.getCurrentUser();
        Assignment a = firstAssignment(student);
        student.submit(st, a, file("v1.zip", 100));
        Path v1 = dataDir.resolve("storage").resolve(student.mySubmissions().get(0).getStorageKey());
        assertTrue(Files.exists(v1));

        student.submit(st, a, file("v2.zip", 200));
        assertFalse(Files.exists(v1));
        Submission latest = student.mySubmissions().get(0);
        Path v2 = dataDir.resolve("storage").resolve(latest.getStorageKey());
        assertEquals("v2.zip", latest.getFileName());
        assertEquals(1, student.mySubmissions().size());
        assertTrue(Files.exists(v2));

        student.withdraw(st, a);
        assertTrue(student.mySubmissions().isEmpty());
        assertFalse(Files.exists(v2));
        assertFalse(Files.exists(v2.getParent())); // 空資料夾也一起清掉
    }

    @Test
    void permissionChecks() throws Exception {
        ApiClient s1 = login("S001");
        s1.submit((Student) s1.getCurrentUser(), firstAssignment(s1), file("x.zip", 10));
        ApiClient s2 = login("S002");
        assertThrows(UnauthorizedException.class, () -> s2.download("A001", "S001", tmp.resolve("steal")));
        assertThrows(UnauthorizedException.class, () -> s2.roster("A001"));
        assertThrows(UnauthorizedException.class, () -> s2.createAssignment(form("x", 1, false, LocalDateTime.now(clock))));
        ApiClient anonymous = new ApiClient(baseUrl);
        assertThrows(UnauthorizedException.class, () -> anonymous.listAssignments(null));
    }

    @Test
    void forgedUploadUrlIsRejected() throws Exception {
        HttpResponse<String> res = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(baseUrl + "/files/upload?t=abc.def"))
                        .PUT(HttpRequest.BodyPublishers.ofString("hack")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(403, res.statusCode());
        HttpResponse<String> health = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(baseUrl + "/health")).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals("OK", health.body());
    }

    @Test
    void teacherCanEditAndDelete() throws Exception {
        ApiClient teacher = login("T001");
        Assignment a = teacher.createAssignment(form("期中報告", 10, false, LocalDateTime.now(clock).plusDays(3)));
        assertEquals("A002", a.getId());
        Assignment edited = teacher.updateAssignment(a.getId(), form("期中報告（修改）", 15, true, a.getDueTime()));
        assertEquals("期中報告（修改）", edited.getTitle());
        assertEquals(1, teacher.listAssignments("修改").size());
        teacher.deleteAssignment(a.getId());
        assertEquals(1, teacher.listAssignments(null).size());
    }

    @Test
    void dataAndLoginSurviveRestart() throws Exception {
        ApiClient student = login("S001");
        student.submit((Student) student.getCurrentUser(), firstAssignment(student), file("keep.zip", 42));
        server.stop();
        startServer(); // 模擬換一台 EC2（同樣的資料夾與 TOKEN_SECRET）
        // 舊的 token 在新伺服器上仍然有效，資料也還在
        assertEquals("keep.zip", student.mySubmissions().get(0).getFileName());
    }

    private static AssignmentForm form(String title, int mb, boolean late, LocalDateTime due) {
        AssignmentForm f = new AssignmentForm();
        f.title = title;
        f.courseId = "C001";
        f.description = "說明";
        f.dueTime = due;
        f.maxSizeMb = mb;
        f.allowLate = late;
        return f;
    }
}
