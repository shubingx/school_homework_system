package homework;

import homework.client.api.ApiClient;
import homework.common.JsonUtil;
import homework.common.dto.LoginRequest;
import homework.common.dto.LoginResponse;
import homework.common.dto.UploadUrlRequest;
import homework.common.dto.UploadUrlResponse;
import homework.common.dto.AssignmentView;
import homework.common.dto.RosterEntry;
import homework.common.exception.NotFoundException;
import homework.common.exception.UnauthorizedException;
import homework.common.exception.ValidationException;
import homework.common.model.Assignment;
import homework.common.model.Grade;
import homework.common.model.Student;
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
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 評分與評語：老師打分數、學生看到成績、評分後不能重交、權限、匯出、重啟後還在 */
class GradeTest {
    @TempDir
    Path tmp;

    private MutableClock clock;
    private ServerApp server;
    private String baseUrl;
    private Path dataDir;

    @BeforeAll
    static void fastHashing() {
        PasswordUtil.setIterationsForTesting(1000);
    }

    @BeforeEach
    void start() throws Exception {
        clock = new MutableClock(Instant.parse("2026-12-01T02:00:00Z"), ZoneId.of("Asia/Taipei"));
        dataDir = tmp.resolve("data");
        startServer(0);
    }

    private void startServer(int port) throws Exception {
        ServerConfig c = new ServerConfig();
        c.port = port;
        c.dataDir = dataDir.toString();
        c.storage = "local";
        c.tokenSecret = "test-secret-test-secret-test-secret";
        server = new ServerApp(c, clock);
        server.start();
        baseUrl = "http://localhost:" + server.getPort();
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
        Files.write(p, new byte[bytes]);
        return p;
    }

    /** S001 交作業一，回傳作業 */
    private Assignment submitAsS001() throws Exception {
        ApiClient s = login("S001");
        Assignment a = s.listAssignments(null).get(0).assignment;
        s.submit((Student) s.getCurrentUser(), a, file("hw.zip", 100));
        return a;
    }

    @Test
    void teacherGradesAndStudentSeesScoreAndComment() throws Exception {
        submitAsS001();
        ApiClient teacher = login("T001");
        Grade g = teacher.grade("A001", "S001", 92, "  寫得很好，\n註解再多一點會更好  ");
        assertEquals(92, g.getScore());
        assertEquals("寫得很好，\n註解再多一點會更好", g.getComment()); // 前後空白會去掉、換行保留

        AssignmentView sv = login("S001").listAssignments(null).get(0);
        assertNotNull(sv.myGrade);
        assertEquals(92, sv.myGrade.getScore());
        assertTrue(sv.myGrade.isPassed());
        assertNull(login("S002").listAssignments(null).get(0).myGrade); // 別人看不到

        AssignmentView tv = teacher.listAssignments(null).get(0);
        assertEquals(1, tv.gradedCount);
        List<RosterEntry> roster = teacher.roster("A001");
        assertEquals(92, roster.get(0).grade.getScore());
        assertNull(roster.get(1).grade);

        teacher.grade("A001", "S001", 55, ""); // 改分數
        AssignmentView again = login("S001").listAssignments(null).get(0);
        assertEquals(55, again.myGrade.getScore());
        assertFalse(again.myGrade.isPassed());
    }

    @Test
    void scoreAndCommentAreValidated() throws Exception {
        submitAsS001();
        ApiClient teacher = login("T001");
        assertThrows(ValidationException.class, () -> teacher.grade("A001", "S001", -1, ""));
        assertThrows(ValidationException.class, () -> teacher.grade("A001", "S001", 101, ""));
        assertThrows(ValidationException.class, () -> teacher.grade("A001", "S001", 80, "很".repeat(501)));
        assertEquals(0, teacher.grade("A001", "S001", 0, "很".repeat(500)).getScore());   // 邊界值可以
        assertEquals(100, teacher.grade("A001", "S001", 100, "").getScore());
        // 沒繳交、不存在的學生不能評分
        assertThrows(NotFoundException.class, () -> teacher.grade("A001", "S002", 80, ""));
        assertThrows(NotFoundException.class, () -> teacher.grade("A999", "S001", 80, ""));
    }

    @Test
    void onlyTheAssignmentsTeacherCanGrade() throws Exception {
        submitAsS001();
        ApiClient s1 = login("S001");
        assertThrows(UnauthorizedException.class, () -> s1.grade("A001", "S001", 100, "自己打 100 分"));
        assertThrows(UnauthorizedException.class, () -> s1.removeGrade("A001", "S001"));

        // 另一位老師：測試沒有設 TEACHER_CODE，所以直接把帳號寫進資料檔（伺服器每次請求都會重新讀檔）
        Files.write(dataDir.resolve("users.csv"),
                (new String(Files.readAllBytes(dataDir.resolve("users.csv")), StandardCharsets.UTF_8)
                        + "T002,李老師,TEACHER," + PasswordUtil.hash("1234") + ",0\n").getBytes(StandardCharsets.UTF_8));
        ApiClient other = login("T002");
        assertThrows(UnauthorizedException.class, () -> other.grade("A001", "S001", 0, ""));
    }

    @Test
    void gradedSubmissionIsLockedUntilTeacherClearsGrade() throws Exception {
        Assignment a = submitAsS001();
        ApiClient teacher = login("T001");
        teacher.grade("A001", "S001", 70, "");

        ApiClient s1 = login("S001");
        Student st = (Student) s1.getCurrentUser();
        ValidationException e = assertThrows(ValidationException.class, () -> s1.submit(st, a, file("v2.zip", 200)));
        assertTrue(e.getMessage().contains("已經評分"));
        assertThrows(ValidationException.class, () -> s1.withdraw(st, a));
        assertEquals(100, s1.mySubmissions().get(0).getFileSize()); // 原本的檔案沒被動到

        teacher.removeGrade("A001", "S001");
        assertNull(s1.listAssignments(null).get(0).myGrade);
        assertEquals(200, s1.submit(st, a, file("v2.zip", 200)).getFileSize()); // 清除後可以重交
        assertThrows(NotFoundException.class, () -> teacher.removeGrade("A001", "S001")); // 已經沒有成績
    }

    @Test
    void exportIncludesScoreAndComment() throws Exception {
        submitAsS001();
        ApiClient teacher = login("T001");
        teacher.grade("A001", "S001", 88, "=很好, 加油");
        Path csv = tmp.resolve("export.csv");
        teacher.exportCsv("A001", csv);
        String text = new String(Files.readAllBytes(csv), StandardCharsets.UTF_8);
        assertTrue(text.contains("分數,評語"));
        assertTrue(text.contains(",88,\"'=很好, 加油\""), text); // 評語含逗號會加引號；= 開頭防公式注入
    }

    @Test
    void gradesSurviveRestartAndAreDeletedWithAssignment() throws Exception {
        submitAsS001();
        login("T001").grade("A001", "S001", 77, "保留");
        int port = server.getPort();
        server.stop();
        startServer(port);
        assertEquals(77, login("S001").listAssignments(null).get(0).myGrade.getScore());
        assertTrue(Files.readAllLines(dataDir.resolve("grades.csv")).get(1).startsWith("A001,S001,77,保留,"));

        login("T001").deleteAssignment("A001");
        assertEquals(1, Files.readAllLines(dataDir.resolve("grades.csv")).size()); // 只剩標題列
    }

    @Test
    void gradeThatArrivesDuringUploadBlocksTheConfirm() throws Exception {
        // 學生已申請上傳、檔案也傳上去了，按「確認」之前老師剛好評分 → 確認要被擋下，原本的繳交不變
        submitAsS001();
        HttpClient http = HttpClient.newHttpClient();
        String token = JsonUtil.fromJson(post(http, "/api/login", null,
                JsonUtil.toJson(new LoginRequest("S001", "1234"))), LoginResponse.class).token;
        UploadUrlRequest req = new UploadUrlRequest();
        req.assignmentId = "A001";
        req.fileName = "v2.zip";
        req.fileSize = 50;
        UploadUrlResponse up = JsonUtil.fromJson(
                post(http, "/api/submissions/upload-url", token, JsonUtil.toJson(req)), UploadUrlResponse.class);
        http.send(HttpRequest.newBuilder(URI.create(baseUrl).resolve(up.uploadUrl))
                .PUT(HttpRequest.BodyPublishers.ofByteArray(new byte[50])).build(), HttpResponse.BodyHandlers.ofString());

        login("T001").grade("A001", "S001", 60, "");

        HttpResponse<String> res = http.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/submissions/confirm"))
                .header("Authorization", "Bearer " + token)
                .POST(HttpRequest.BodyPublishers.ofString("{\"ticket\":\"" + up.ticket + "\"}")).build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(400, res.statusCode());
        assertTrue(res.body().contains("已經評分"));
        assertEquals("hw.zip", login("S001").mySubmissions().get(0).getFileName());
    }

    private String post(HttpClient http, String path, String token, String json) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        if (token != null) b.header("Authorization", "Bearer " + token);
        HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, r.statusCode(), r.body());
        return r.body();
    }
}
