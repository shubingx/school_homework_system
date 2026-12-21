package homework;

import homework.common.exception.DeadlinePassedException;
import homework.common.exception.FileTooLargeException;
import homework.common.exception.LoginFailedException;
import homework.common.exception.NotFoundException;
import homework.common.exception.StorageException;
import homework.common.exception.SubmissionException;
import homework.common.exception.TooManyAttemptsException;
import homework.common.exception.UnauthorizedException;
import homework.common.exception.ValidationException;
import homework.common.model.Assignment;
import homework.common.model.AssignmentStatus;
import homework.common.model.Course;
import homework.common.model.MenuHost;
import homework.common.model.Role;
import homework.common.model.Student;
import homework.common.model.Submission;
import homework.common.model.Teacher;
import homework.common.model.User;
import homework.server.service.LoginThrottle;
import homework.server.service.TokenSigner;
import homework.server.storage.FileStorage;
import homework.server.storage.LocalFileStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 物件導向設計本身的單元測試（不啟動伺服器）：
 * 繼承、抽象類別、多型、介面、例外階層、Comparable 排序。
 * 寫物件導向報告時，可以拿這份測試當「每個 OOP 概念都有被驗證」的證據。
 */
class OopModelTest {
    @TempDir
    Path tmp;

    /** 記錄被呼叫了哪個方法的假 MenuHost，用來驗證多型 */
    private static class RecordingHost implements MenuHost {
        final List<String> calls = new ArrayList<>();
        @Override public void showStudentMenu(Student s) { calls.add("student:" + s.getId()); }
        @Override public void showTeacherMenu(Teacher t) { calls.add("teacher:" + t.getId()); }
    }

    @Test
    void factoryCreatesRightSubclass() {
        User s = User.create("S001", "陳小明", Role.STUDENT, "h");
        User t = User.create("T001", "王老師", Role.TEACHER, "h");
        assertInstanceOf(Student.class, s);
        assertInstanceOf(Teacher.class, t);
        assertEquals(Role.STUDENT, s.getRole());
        assertEquals(Role.TEACHER, t.getRole());
        assertEquals("陳小明 (S001)", s.toString());
    }

    @Test
    void displayMenuIsPolymorphic() {
        // 同一行 u.displayMenu(host)，依實際型別呼叫不同的方法，不需要 if 判斷身分
        List<User> users = Arrays.asList(
                new Student("S001", "a", null), new Teacher("T001", "b", null), new Student("S002", "c", null));
        RecordingHost host = new RecordingHost();
        for (User u : users) u.displayMenu(host);
        assertEquals(Arrays.asList("student:S001", "teacher:T001", "student:S002"), host.calls);
    }

    @Test
    void assignmentStatusFollowsDeadline() {
        LocalDateTime due = LocalDateTime.of(2026, 12, 25, 23, 59);
        Assignment strict = new Assignment("A1", "t", "C1", "", due, 10, false, "T001");
        Assignment lenient = new Assignment("A2", "t", "C1", "", due, 10, true, "T001");
        assertEquals(AssignmentStatus.OPEN, strict.getStatus(due));                 // 23:59:00 準時
        assertEquals(AssignmentStatus.OPEN, strict.getStatus(due.plusSeconds(59))); // 23:59:59 也還算準時
        assertEquals(AssignmentStatus.CLOSED, strict.getStatus(due.plusMinutes(1))); // 00:00:00 關閉
        assertEquals(AssignmentStatus.LATE_ALLOWED, lenient.getStatus(due.plusDays(1)));
        assertEquals(10L * 1024 * 1024, strict.getMaxSizeBytes());
    }

    @Test
    void assignmentsSortByDueTime() {
        LocalDateTime base = LocalDateTime.of(2026, 12, 1, 0, 0);
        List<Assignment> list = new ArrayList<>(Arrays.asList(
                new Assignment("A3", "c", "C1", "", base.plusDays(3), 1, false, "T"),
                new Assignment("A1", "a", "C1", "", base.plusDays(1), 1, false, "T"),
                new Assignment("A2", "b", "C1", "", base.plusDays(2), 1, false, "T")));
        Collections.sort(list); // 用 Comparable.compareTo
        assertEquals("A1", list.get(0).getId());
        assertEquals("A3", list.get(2).getId());
    }

    @Test
    void allBusinessExceptionsShareOneParent() {
        // 前端只要 catch (SubmissionException e) 就能顯示所有業務錯誤；需要時再分別 catch 子類別
        List<SubmissionException> all = Arrays.asList(
                new DeadlinePassedException("x"), new FileTooLargeException("x"), new LoginFailedException("x"),
                new NotFoundException("x"), new StorageException("x", null), new TooManyAttemptsException("x"),
                new UnauthorizedException("x"), new ValidationException("x"));
        for (SubmissionException e : all) {
            // 都繼承 Exception 而不是 RuntimeException（checked exception），呼叫端忘記處理時編譯就會報錯
            assertEquals("x", e.getMessage());
        }
    }

    @Test
    void courseJoinCodeAndSubmissionKey() {
        Course c = new Course("C001", "OOP", "T001", "");
        assertFalse(c.isJoinCodeEnabled());
        c.setJoinCode("ABC234");
        assertTrue(c.isJoinCodeEnabled());
        assertEquals("A001|S001", Submission.key("A001", "S001"));
    }

    @Test
    void fileStorageInterfaceWorksThroughParentType(@TempDir Path dir) throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-01T00:00:00Z"), ZoneId.of("Asia/Taipei"));
        // 變數型別是介面 FileStorage；換成 S3FileStorage 時下面的程式碼完全不用改
        FileStorage storage = new LocalFileStorage(dir, new TokenSigner("k-k-k-k-k-k-k-k-k-k-k-k-k-k-k-k"), clock);
        assertEquals(-1, storage.size("submissions/A1/S1/x/a.txt"));
        assertTrue(storage.createUploadUrl("submissions/A1/S1/x/a.txt", 3, Duration.ofMinutes(1))
                .startsWith("/files/upload?t="));
        Path f = dir.resolve("submissions/A1/S1/x/a.txt");
        Files.createDirectories(f.getParent());
        Files.write(f, new byte[]{1, 2, 3});
        assertEquals(3, storage.size("submissions/A1/S1/x/a.txt"));
        storage.delete("submissions/A1/S1/x/a.txt");
        storage.delete("submissions/A1/S1/x/a.txt"); // 刪兩次不算錯
        assertEquals(-1, storage.size("submissions/A1/S1/x/a.txt"));
        assertThrows(StorageException.class, () -> storage.size("../../outside.txt")); // 不能跳出資料夾
    }

    @Test
    void wholeClassroomBehindOneIpCanRegister() throws Exception {
        // 電腦教室全班共用一個對外 IP：第一堂課 50 人一起註冊不能被擋
        MutableClock clock = new MutableClock(Instant.parse("2026-12-01T00:00:00Z"), ZoneId.of("Asia/Taipei"));
        LoginThrottle t = new LoginThrottle(clock);
        for (int i = 0; i < 50; i++) {
            t.checkRegister("1.2.3.4");
            t.recordRegister("1.2.3.4");
        }
        // 但同一個 IP 一小時內灌太多帳號還是會被擋
        for (int i = 0; i < 10; i++) t.recordRegister("1.2.3.4");
        assertThrows(TooManyAttemptsException.class, () -> t.checkRegister("1.2.3.4"));
        clock.advance(Duration.ofMinutes(61));
        t.checkRegister("1.2.3.4"); // 一小時後解除
    }

    @Test
    void oneAccountIsLockedAfterFiveWrongPasswords() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-01T00:00:00Z"), ZoneId.of("Asia/Taipei"));
        LoginThrottle t = new LoginThrottle(clock);
        for (int i = 0; i < 5; i++) {
            t.checkLogin("S001", "1.2.3.4");
            t.recordLoginFailure("S001", "1.2.3.4");
        }
        assertThrows(TooManyAttemptsException.class, () -> t.checkLogin("S001", "1.2.3.4"));
        t.checkLogin("S002", "1.2.3.4"); // 同教室的其他同學不受影響
        t.checkLogin("S001", "5.6.7.8"); // 別的網路的人鎖不到你：本人從家裡還是能登入
        clock.advance(Duration.ofMinutes(4));
        assertThrows(TooManyAttemptsException.class, () -> t.checkLogin("S001", "1.2.3.4"));
        clock.advance(Duration.ofMinutes(2)); // 5 分鐘後解鎖
        t.checkLogin("S001", "1.2.3.4");
    }

    @Test
    void deleteQuietlyNeverFailsTheCaller(@TempDir Path dir) throws Exception {
        // 紀錄已經刪掉之後才清檔案：刪檔失敗只記 log，不能讓使用者的操作失敗
        FileStorage broken = new LocalFileStorage(dir, new TokenSigner("k-k-k-k-k-k-k-k-k-k-k-k-k-k-k-k"),
                new MutableClock(Instant.parse("2026-12-01T00:00:00Z"), ZoneId.of("Asia/Taipei"))) {
            @Override
            public void delete(String key) throws StorageException {
                throw new StorageException("S3 暫時連不上", null);
            }
        };
        broken.deleteQuietly("submissions/A1/S1/x/a.txt");
    }
}
