package homework;

import homework.client.api.ApiClient;
import homework.common.JsonUtil;
import homework.common.dto.AssignmentForm;
import homework.common.dto.LoginRequest;
import homework.common.dto.LoginResponse;
import homework.common.dto.RosterEntry;
import homework.common.dto.UploadUrlRequest;
import homework.common.dto.UploadUrlResponse;
import homework.common.exception.NotFoundException;
import homework.common.exception.StorageException;
import homework.common.exception.SubmissionException;
import homework.common.exception.UnauthorizedException;
import homework.common.model.Assignment;
import homework.common.model.Student;
import homework.common.model.Submission;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 實際使用時會遇到的邊界情況：
 * 上傳到一半中斷、同時很多人繳交、憑證被別人拿去用、檔名夾帶路徑、資料檔被手動改壞……
 */
class EdgeCaseTest {
    @TempDir
    Path tmp;

    private MutableClock clock;
    private ServerApp server;
    private String baseUrl;
    private Path dataDir;
    private final HttpClient http = HttpClient.newHttpClient();

    @BeforeAll
    static void fastHashing() {
        PasswordUtil.setIterationsForTesting(1000);
    }

    @BeforeEach
    void start() throws Exception {
        clock = new MutableClock(Instant.parse("2026-12-01T02:00:00Z"), ZoneId.of("Asia/Taipei"));
        dataDir = tmp.resolve("data");
        server = new ServerApp(config(), clock);
        server.start();
        baseUrl = "http://localhost:" + server.getPort();
    }

    @AfterEach
    void stop() {
        if (server != null) server.stop();
    }

    private ServerConfig config() {
        ServerConfig c = new ServerConfig();
        c.port = 0;
        c.dataDir = dataDir.toString();
        c.storage = "local";
        c.tokenSecret = "test-secret-test-secret-test-secret";
        return c;
    }

    private ApiClient login(String id) throws Exception {
        ApiClient api = new ApiClient(baseUrl);
        api.login(id, "1234");
        return api;
    }

    private Path file(String name, int bytes, int seed) throws Exception {
        Path p = tmp.resolve(name);
        byte[] data = new byte[bytes];
        for (int i = 0; i < bytes; i++) data[i] = (byte) ((i + seed) % 251);
        Files.write(p, data);
        return p;
    }

    // ---------- 直接打 HTTP（模擬前端做到一半就斷線、或有人自己寫程式亂送請求） ----------

    private String rawToken(String id) throws Exception {
        String body = post("/api/login", null, JsonUtil.toJson(new LoginRequest(id, "1234"))).body();
        return JsonUtil.fromJson(body, LoginResponse.class).token;
    }

    private HttpResponse<String> post(String path, String token, String json) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        if (token != null) b.header("Authorization", "Bearer " + token);
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private UploadUrlResponse requestUpload(String token, String assignmentId, String fileName, long size)
            throws Exception {
        UploadUrlRequest req = new UploadUrlRequest();
        req.assignmentId = assignmentId;
        req.fileName = fileName;
        req.fileSize = size;
        HttpResponse<String> res = post("/api/submissions/upload-url", token, JsonUtil.toJson(req));
        assertEquals(200, res.statusCode(), res.body());
        return JsonUtil.fromJson(res.body(), UploadUrlResponse.class);
    }

    private int put(String uploadUrl, byte[] data) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(baseUrl).resolve(uploadUrl))
                        .PUT(HttpRequest.BodyPublishers.ofByteArray(data)).build(),
                HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    private HttpResponse<String> confirm(String token, String ticket) throws Exception {
        return post("/api/submissions/confirm", token, "{\"ticket\":\"" + ticket + "\"}");
    }

    // ---------- 測試 ----------

    @Test
    void abortedResubmitWithSameFileNameKeepsPreviousFile() throws Exception {
        ApiClient student = login("S001");
        Student st = (Student) student.getCurrentUser();
        Assignment a = student.listAssignments(null).get(0).assignment;
        Path v1 = file("hw.zip", 100, 1);
        student.submit(st, a, v1);

        // 同樣檔名重交：檔案傳上去了，但還沒按到「確認」就斷線
        String token = rawToken("S001");
        UploadUrlResponse up = requestUpload(token, "A001", "hw.zip", 300);
        assertEquals(200, put(up.uploadUrl, new byte[300]));

        // 老師下載到的仍然要是第一次正式繳交的檔案（不能被沒完成的上傳蓋掉）
        ApiClient teacher = login("T001");
        Path dl = tmp.resolve("dl.zip");
        teacher.download("A001", "S001", dl);
        assertArrayEquals(Files.readAllBytes(v1), Files.readAllBytes(dl));
        assertEquals(100, teacher.roster("A001").get(0).submission.getFileSize());

        // 重新完整交一次，同樣檔名也能正確取代
        Path v2 = file("hw.zip", 200, 7);
        student.submit(st, a, v2);
        teacher.download("A001", "S001", dl);
        assertArrayEquals(Files.readAllBytes(v2), Files.readAllBytes(dl));
    }

    @Test
    void ticketCannotBeUsedByAnotherStudentOrAfterExpiry() throws Exception {
        String s1 = rawToken("S001");
        UploadUrlResponse up = requestUpload(s1, "A001", "a.txt", 10);
        assertEquals(200, put(up.uploadUrl, new byte[10]));

        String s2 = rawToken("S002");
        assertEquals(403, confirm(s2, up.ticket).statusCode()); // 拿別人的憑證

        clock.advance(Duration.ofMinutes(11));                  // 憑證 10 分鐘就過期
        assertEquals(403, confirm(s1, up.ticket).statusCode());
    }

    @Test
    void uploadMustMatchRequestedSize() throws Exception {
        String s1 = rawToken("S001");
        UploadUrlResponse up = requestUpload(s1, "A001", "a.txt", 10);
        assertEquals(413, put(up.uploadUrl, new byte[11]));     // 申請 10 bytes 卻傳更多
        assertEquals(400, put(up.uploadUrl, new byte[5]));      // 傳不完整
        assertEquals(400, confirm(s1, up.ticket).statusCode()); // 沒有檔案就不能登記
    }

    @Test
    void fileNameWithPathIsStrippedToBaseName() throws Exception {
        String s1 = rawToken("S001");
        UploadUrlResponse up = requestUpload(s1, "A001", "..\\..\\..\\Windows\\evil:name?.txt", 4);
        assertEquals(200, put(up.uploadUrl, new byte[4]));
        assertEquals(200, confirm(s1, up.ticket).statusCode());

        Submission s = login("S001").mySubmissions().get(0);
        assertEquals("evil_name_.txt", s.getFileName());
        assertTrue(s.getStorageKey().startsWith("submissions/A001/S001/"));
        assertTrue(Files.isRegularFile(dataDir.resolve("storage").resolve(s.getStorageKey())));
    }

    @Test
    void emptyFileAndMissingAssignmentAreRejected() throws Exception {
        ApiClient student = login("S001");
        Student st = (Student) student.getCurrentUser();
        Assignment a = student.listAssignments(null).get(0).assignment;
        SubmissionException e = assertThrows(SubmissionException.class,
                () -> student.submit(st, a, file("empty.txt", 0, 0)));
        assertTrue(e.getMessage().contains("空"));

        Assignment ghost = new Assignment("A999", "x", "C001", "", a.getDueTime(), 1, false, "T001");
        assertThrows(NotFoundException.class, () -> student.submit(st, ghost, file("x.txt", 1, 0)));
    }

    @Test
    void studentRemovedFromCourseCanNoLongerSubmit() throws Exception {
        ApiClient teacher = login("T001");
        teacher.removeStudent("C001", "S003");
        ApiClient s3 = login("S003");
        assertTrue(s3.listAssignments(null).isEmpty());
        Assignment a = login("S001").listAssignments(null).get(0).assignment;
        assertThrows(UnauthorizedException.class,
                () -> s3.submit((Student) s3.getCurrentUser(), a, file("x.txt", 5, 0)));
    }

    @Test
    void deadlineCoversTheWholeLastMinute() throws Exception {
        ApiClient teacher = login("T001");
        AssignmentForm f = new AssignmentForm();
        f.title = "整點截止";
        f.courseId = "C001";
        f.dueTime = LocalDateTime.now(clock).plusMinutes(30).withSecond(0).withNano(0);
        f.maxSizeMb = 1;
        Assignment a = teacher.createAssignment(f);
        ApiClient student = login("S002");
        Student st = (Student) student.getCurrentUser();

        // 畫面寫「23:59 截止」：23:59:59 交還算準時，到下一分鐘的 00:00:00 才關閉
        clock.advance(Duration.between(LocalDateTime.now(clock), a.getDueTime()).plusSeconds(59));
        assertNotNull(student.submit(st, a, file("ontime.txt", 3, 0)));
        clock.advance(Duration.ofSeconds(1));                                        // 下一分鐘
        assertThrows(homework.common.exception.DeadlinePassedException.class,
                () -> student.submit(st, a, file("late.txt", 3, 0)));
    }

    /** 建一份 dueInMinutes 分鐘後截止的作業，回傳作業編號 */
    private String assignmentDueIn(int dueInMinutes, boolean allowLate) throws Exception {
        AssignmentForm f = new AssignmentForm();
        f.title = "確認時重查截止" + allowLate;
        f.courseId = "C001";
        f.dueTime = LocalDateTime.now(clock).plusMinutes(dueInMinutes).withSecond(0).withNano(0);
        f.maxSizeMb = 1;
        f.allowLate = allowLate;
        return login("T001").createAssignment(f).getId();
    }

    @Test
    void ticketFromBeforeDeadlineOnlyGetsTwoMinutesOfGrace() throws Exception {
        String strict = assignmentDueIn(1, false);
        String lenient = assignmentDueIn(1, true);
        String s1 = rawToken("S001");
        String s2 = rawToken("S002");
        // 截止前就申請好上傳網址（準時）
        UploadUrlResponse a = requestUpload(s1, strict, "a.txt", 10);
        UploadUrlResponse b = requestUpload(s2, strict, "b.txt", 10);
        UploadUrlResponse c = requestUpload(s1, lenient, "c.txt", 10);
        assertEquals(200, put(a.uploadUrl, new byte[10]));
        assertEquals(200, put(b.uploadUrl, new byte[10]));
        assertEquals(200, put(c.uploadUrl, new byte[10]));

        // 關閉後 1 分 30 秒才確認：還在 2 分鐘寬限內，算準時，繳交時間記的是確認的時間
        clock.advance(Duration.ofSeconds(60 + 60 + 90)); // 現在時間 → 截止那一分鐘 → 關閉 → +90 秒
        LocalDateTime confirmedAt = LocalDateTime.now(clock).withNano(0);
        HttpResponse<String> ok = confirm(s1, a.ticket);
        assertEquals(200, ok.statusCode(), ok.body());
        Submission sa = JsonUtil.fromJson(ok.body(), Submission.class);
        assertEquals(homework.common.model.SubmissionStatus.ON_TIME, sa.getStatus());
        assertEquals(confirmedAt, sa.getSubmittedAt());

        // 超過寬限：不收遲交的作業拒絕，收遲交的作業改記遲交
        clock.advance(Duration.ofMinutes(1));
        assertEquals(409, confirm(s2, b.ticket).statusCode()); // 截止後才傳完
        HttpResponse<String> late = confirm(s1, c.ticket);
        assertEquals(200, late.statusCode(), late.body());
        assertEquals(homework.common.model.SubmissionStatus.LATE,
                JsonUtil.fromJson(late.body(), Submission.class).getStatus());
    }

    @Test
    void manyStudentsSubmittingAtTheSameTimeAreAllRecorded() throws Exception {
        int n = 30;
        List<String> ids = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            String id = String.format("B%03d", i);
            new ApiClient(baseUrl).register(id, "學生" + i, "abcd1234", null);
            ids.add(id);
        }
        ApiClient teacher = login("T001");
        teacher.addStudents("C001", ids);
        Assignment a = teacher.listAssignments(null).get(0).assignment;

        ExecutorService pool = Executors.newFixedThreadPool(15);
        try {
            List<Future<Submission>> results = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                String id = ids.get(i);
                Path f = file("hw-" + id + ".zip", 2000 + i, i);
                results.add(pool.submit(() -> {
                    ApiClient api = new ApiClient(baseUrl);
                    Student st = (Student) api.login(id, "abcd1234");
                    return api.submit(st, a, f);
                }));
            }
            for (Future<Submission> r : results) assertNotNull(r.get());
        } finally {
            pool.shutdown();
        }
        List<RosterEntry> roster = teacher.roster("A001");
        long submitted = roster.stream().filter(e -> e.submission != null).count();
        assertEquals(n, submitted);
        assertEquals(n + 3, roster.size());
    }

    @Test
    void brokenDataFileGivesClearErrorInsteadOfCrash() throws Exception {
        server.stop();
        server = null;
        Path users = dataDir.resolve("users.csv");
        List<String> lines = new ArrayList<>(Files.readAllLines(users, StandardCharsets.UTF_8));
        lines.add("S999,壞掉的一行");  // 少了好幾個欄位（例如有人用 Excel 手動改過）
        Files.write(users, lines, StandardCharsets.UTF_8);

        StorageException e = assertThrows(StorageException.class, () -> new ServerApp(config(), clock));
        assertTrue(e.getMessage().contains("users.csv"), e.getMessage());
        assertTrue(e.getMessage().contains("第 " + lines.size() + " 行"), e.getMessage());
    }

    @Test
    void withdrawnFileCannotBeDownloadedAnymore() throws Exception {
        ApiClient student = login("S001");
        Student st = (Student) student.getCurrentUser();
        Assignment a = student.listAssignments(null).get(0).assignment;
        student.submit(st, a, file("w.zip", 10, 0));
        student.withdraw(st, a);
        assertThrows(NotFoundException.class, () -> login("T001").download("A001", "S001", tmp.resolve("x")));
        assertEquals(Collections.emptyList(), student.mySubmissions());
    }
}
