package homework;

import homework.client.LoadTest;
import homework.client.api.ApiClient;
import homework.common.exception.UnauthorizedException;
import homework.common.model.Assignment;
import homework.common.model.Student;
import homework.server.ServerApp;
import homework.server.ServerConfig;
import homework.server.service.PasswordUtil;
import homework.tools.SeedData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 測試資料產生器（SeedData）與壓力測試工具（LoadTest）本身能正常運作 */
class LoadToolsTest {
    @TempDir
    Path tmp;

    private ServerApp server;
    private String baseUrl;
    private Path dataDir;

    @BeforeAll
    static void fastHashing() {
        PasswordUtil.setIterationsForTesting(1000);
    }

    @BeforeEach
    void start() throws Exception {
        dataDir = tmp.resolve("data");
        SeedData.main(new String[]{"--data-dir", dataDir.toString(), "--students", "10"});
        ServerConfig config = new ServerConfig();
        config.port = 0;
        config.dataDir = dataDir.toString();
        config.storage = "local";
        config.tokenSecret = "test-secret";
        server = new ServerApp(config, Clock.system(ZoneId.of("Asia/Taipei")));
        server.start();
        baseUrl = "http://localhost:" + server.getPort();
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    @Test
    void seededStudentCanLoginAndSeeOnlyLoadCourse() throws Exception {
        ApiClient api = new ApiClient(baseUrl);
        Student st = (Student) api.login("LT0010", SeedData.DEFAULT_PASSWORD);
        List<homework.common.dto.AssignmentView> list = api.listAssignments(null);
        assertEquals(1, list.size(), "測試學生只修了 CLOAD，只看得到 ALOAD");
        Assignment a = list.get(0).assignment;
        assertEquals(SeedData.ASSIGNMENT, a.getId());

        // 沒修的課（CLOADX）交不了：越權測試要用到這個前提
        Assignment other = new Assignment(SeedData.ASSIGNMENT_X, "x", SeedData.COURSE_X, "",
                a.getDueTime(), 20, false, SeedData.TEACHER);
        Path f = Files.write(tmp.resolve("hw.zip"), new byte[]{1, 2, 3});
        assertThrows(UnauthorizedException.class, () -> api.submit(st, other, f));
        api.submit(st, a, f);
    }

    @Test
    void seedingTwiceDoesNotDuplicateAndCleanRemovesEverything() throws Exception {
        SeedData.main(new String[]{"--data-dir", dataDir.toString(), "--students", "10"});
        List<String> users = Files.readAllLines(dataDir.resolve("users.csv"), StandardCharsets.UTF_8);
        assertEquals(1 + 11, users.size(), "標題列 + 10 位學生 + 1 位老師");

        SeedData.main(new String[]{"--data-dir", dataDir.toString(), "--clean"});
        String all = String.join("\n", Files.readAllLines(dataDir.resolve("users.csv")))
                + String.join("\n", Files.readAllLines(dataDir.resolve("assignments.csv")))
                + String.join("\n", Files.readAllLines(dataDir.resolve("enrollments.csv")));
        assertFalse(all.contains("LT0"));
        assertFalse(all.contains("ALOAD"));
    }

    @Test
    void loadTestWritesSummaryRowWithAllSuccess() throws Exception {
        Path out = tmp.resolve("result.csv");
        Path raw = tmp.resolve("raw.csv");
        LoadTest.main(new String[]{"--server", baseUrl, "--users", "10", "--rounds", "2", "--size-kb", "4",
                "--label", "unit", "--out", out.toString(), "--raw", raw.toString()});

        List<String> lines = Files.readAllLines(out, StandardCharsets.UTF_8);
        assertEquals(2, lines.size(), "標題列 + 一列結果");
        String[] f = lines.get(1).split(",");
        assertEquals("unit", f[1]);
        assertEquals("20", f[6], "attempts = 10 人 × 2 次");
        assertEquals("20", f[7], "全部成功");
        assertEquals("0", f[8]);
        assertEquals(1 + 20, Files.readAllLines(raw, StandardCharsets.UTF_8).size());
        assertTrue(Files.readString(dataDir.resolve("submissions.csv")).contains("LT0010"));
    }

    @Test
    void loadTestWithLoginConcurrencyStillLogsEveryoneIn() throws Exception {
        Path out = tmp.resolve("result-batched.csv");
        LoadTest.main(new String[]{"--server", baseUrl, "--users", "10", "--size-kb", "4",
                "--login-concurrency", "3", "--label", "batched", "--out", out.toString()});

        String[] f = Files.readAllLines(out, StandardCharsets.UTF_8).get(1).split(",");
        assertEquals("10", f[6], "分批登入後 10 人都有繳交");
        assertEquals("10", f[7], "全部成功");
    }
}
