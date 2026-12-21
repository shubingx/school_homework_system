package homework;

import homework.client.api.ApiClient;
import homework.client.ui.AddStudentsDialog;
import homework.common.dto.AssignmentForm;
import homework.common.dto.CourseMember;
import homework.common.dto.AssignmentView;
import homework.common.dto.CourseView;
import homework.common.dto.EnrollResult;
import homework.common.dto.RosterEntry;
import homework.common.exception.NotFoundException;
import homework.common.exception.TooManyAttemptsException;
import homework.common.exception.UnauthorizedException;
import homework.common.exception.ValidationException;
import homework.common.model.Assignment;
import homework.common.model.Course;
import homework.common.model.Student;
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
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 課程、選課名單、課程代碼，以及舊資料轉換 */
class CourseTest {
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

    private void startServer() throws Exception {
        clock = new MutableClock(Instant.parse("2026-12-01T02:00:00Z"), ZoneId.of("Asia/Taipei"));
        if (dataDir == null) dataDir = tmp.resolve("data");
        ServerConfig config = new ServerConfig();
        config.port = 0;
        config.dataDir = dataDir.toString();
        config.storage = "local";
        config.tokenSecret = "test-secret";
        config.teacherCode = "TEACH-2026";
        server = new ServerApp(config, clock);
        server.start();
        baseUrl = "http://localhost:" + server.getPort();
    }

    @AfterEach
    void stop() {
        if (server != null) server.stop();
    }

    private ApiClient login(String id) throws Exception {
        ApiClient api = new ApiClient(baseUrl);
        api.login(id, "1234");
        return api;
    }

    private Path file(String name) throws Exception {
        Path p = tmp.resolve(name);
        Files.write(p, new byte[]{1, 2, 3});
        return p;
    }

    private AssignmentForm form(String title, String courseId) {
        AssignmentForm f = new AssignmentForm();
        f.title = title;
        f.courseId = courseId;
        f.description = "";
        f.dueTime = LocalDateTime.now(clock).plusDays(3);
        f.maxSizeMb = 5;
        return f;
    }

    @Test
    void studentsOnlySeeAssignmentsOfTheirCourses() throws Exception {
        startServer();
        ApiClient teacher = login("T001");
        Course cloud = teacher.createCourse("雲端運算");
        Assignment lab = teacher.createAssignment(form("Lab 1", cloud.getId()));
        assertEquals("雲端運算", lab.getCourseName());

        // S001 還沒加入「雲端運算」：看不到、也不能交
        ApiClient s1 = login("S001");
        Student st1 = (Student) s1.getCurrentUser();
        assertEquals(1, s1.listAssignments(null).size()); // 只有示範課程的作業一
        assertThrows(UnauthorizedException.class, () -> s1.submit(st1, lab, file("a.zip")));

        // 老師把 S001 加進來之後就看得到、交得了
        EnrollResult r = teacher.addStudents(cloud.getId(), Arrays.asList("s001"));
        assertEquals(Arrays.asList("S001"), r.added);
        assertEquals(2, s1.listAssignments(null).size());
        assertEquals(1, s1.listAssignments(null, cloud.getId()).size());
        s1.submit(st1, lab, file("b.zip"));

        // 繳交名單只列這門課的學生，人數也只算修課學生
        List<RosterEntry> roster = teacher.roster(lab.getId());
        assertEquals(1, roster.size());
        assertEquals("S001", roster.get(0).studentId);
        AssignmentView v = teacher.listAssignments(null, cloud.getId()).get(0);
        assertEquals(1, v.submittedCount);
        assertEquals(1, v.studentCount);

        // S002 沒修這門課，看不到
        assertEquals(1, login("S002").listAssignments(null).size());

        // 移出課程後就看不到了
        teacher.removeStudent(cloud.getId(), "S001");
        assertEquals(1, s1.listAssignments(null).size());
        assertTrue(teacher.roster(lab.getId()).isEmpty());
    }

    @Test
    void importStudentListReportsProblems() throws Exception {
        startServer();
        ApiClient teacher = login("T001");
        Course c = teacher.createCourse("資料結構");
        EnrollResult r = teacher.addStudents(c.getId(),
                Arrays.asList("S001", " s002 ", "S001", "NOBODY", "T001"));
        assertEquals(Arrays.asList("S001", "S002"), r.added);
        assertEquals(Arrays.asList("NOBODY"), r.notFound);
        assertEquals(Arrays.asList("T001"), r.notStudent);

        // 勾選清單：列出所有學生（不含老師），標出誰已在課程裡
        List<CourseMember> candidates = teacher.courseCandidates(c.getId());
        assertEquals(3, candidates.size());
        assertEquals("S001", candidates.get(0).studentId);
        assertTrue(candidates.get(0).enrolled);
        assertFalse(candidates.get(2).enrolled); // S003 還沒加入
        assertThrows(UnauthorizedException.class, () -> login("S001").courseCandidates(c.getId()));

        EnrollResult again = teacher.addStudents(c.getId(), Arrays.asList("S002", "S003"));
        assertEquals(Arrays.asList("S003"), again.added);
        assertEquals(Arrays.asList("S002"), again.alreadyIn);
        assertEquals(3, teacher.courseMembers(c.getId()).size());
    }

    @Test
    void joinCodeCanBeOpenedRegeneratedAndClosed() throws Exception {
        startServer();
        ApiClient teacher = login("T001");
        Course c = teacher.createCourse("網頁設計");
        assertFalse(c.isJoinCodeEnabled()); // 預設不開放

        ApiClient s1 = login("S001");
        assertThrows(NotFoundException.class, () -> s1.joinCourse("ABCDEF"));

        String code = teacher.openJoinCode(c.getId()).getJoinCode();
        assertEquals(6, code.length());
        CourseView joined = s1.joinCourse(code.toLowerCase()); // 大小寫都可以
        assertEquals("網頁設計", joined.course.getName());
        assertEquals("王老師", joined.teacherName);
        assertNull(joined.course.getJoinCode()); // 學生看不到代碼
        assertThrows(ValidationException.class, () -> s1.joinCourse(code)); // 重複加入

        // 換新代碼：舊的不能用
        String newCode = teacher.openJoinCode(c.getId()).getJoinCode();
        assertNotEquals(code, newCode);
        ApiClient s2 = login("S002");
        assertThrows(NotFoundException.class, () -> s2.joinCourse(code));
        s2.joinCourse(newCode);

        // 關閉代碼：誰都不能再用代碼加入
        teacher.closeJoinCode(c.getId());
        assertThrows(NotFoundException.class, () -> login("S003").joinCourse(newCode));
        assertEquals(2, teacher.courseMembers(c.getId()).size());
    }

    @Test
    void guessingJoinCodesIsLimited() throws Exception {
        startServer();
        ApiClient s1 = login("S001");
        for (int i = 0; i < 10; i++) {
            assertThrows(NotFoundException.class, () -> s1.joinCourse("ZZZZZZ"));
        }
        assertThrows(TooManyAttemptsException.class, () -> s1.joinCourse("ZZZZZZ"));
    }

    @Test
    void teachersCannotTouchOtherTeachersCourses() throws Exception {
        startServer();
        ApiClient other = new ApiClient(baseUrl);
        other.register("T002", "李老師", "Passw0rd1", "TEACH-2026");
        assertTrue(other.listCourses().isEmpty()); // 看不到王老師的課

        assertThrows(UnauthorizedException.class, () -> other.createAssignment(form("偷發", "C001")));
        assertThrows(UnauthorizedException.class, () -> other.addStudents("C001", Arrays.asList("S001")));
        assertThrows(UnauthorizedException.class, () -> other.openJoinCode("C001"));
        assertThrows(UnauthorizedException.class, () -> other.courseMembers("C001"));
        assertThrows(UnauthorizedException.class, () -> other.deleteCourse("C001"));

        ApiClient student = login("S001");
        assertThrows(UnauthorizedException.class, () -> student.createCourse("學生開課"));
        assertThrows(UnauthorizedException.class, () -> student.addStudents("C001", Arrays.asList("S002")));
    }

    @Test
    void courseNameRulesAndDelete() throws Exception {
        startServer();
        ApiClient teacher = login("T001");
        assertThrows(ValidationException.class, () -> teacher.createCourse("物件導向程式設計")); // 同名
        assertThrows(ValidationException.class, () -> teacher.createCourse("   "));

        // 有作業的課不能刪；空的課可以
        assertThrows(ValidationException.class, () -> teacher.deleteCourse("C001"));
        Course empty = teacher.createCourse("空課程");
        teacher.addStudents(empty.getId(), Arrays.asList("S001"));
        teacher.deleteCourse(empty.getId());
        assertEquals(1, teacher.listCourses().size());
        assertEquals(1, login("S001").listCourses().size());

        Course renamed = teacher.renameCourse("C001", "Java 程式設計");
        assertEquals("Java 程式設計", renamed.getName());
        assertEquals("Java 程式設計", teacher.listAssignments(null).get(0).assignment.getCourseName());
    }

    @Test
    void legacyAssignmentsAreConvertedToCourses() throws Exception {
        // 模擬舊版資料：作業的課程欄位只是文字，沒有 courses.csv
        dataDir = tmp.resolve("legacy");
        Files.createDirectories(dataDir);
        String h = PasswordUtil.hash("1234");
        Files.write(dataDir.resolve("users.csv"), Arrays.asList(
                "id,name,role,passwordHash,sessionVersion",
                "T001,王老師,TEACHER," + h + ",0",
                "T009,陳老師,TEACHER," + h + ",0",
                "S001,陳小明,STUDENT," + h + ",0",
                "S002,林小華,STUDENT," + h + ",0"), StandardCharsets.UTF_8);
        Files.write(dataDir.resolve("assignments.csv"), Arrays.asList(
                "id,title,course,description,dueTime,maxSizeMb,allowLate,teacherId",
                "A001,作業一,物件導向程式設計,說明,2026-12-27 23:59,20,false,T001",
                "A002,作業二,物件導向程式設計,說明,2026-12-28 23:59,20,false,T001",
                "A003,Lab,雲端運算,說明,2026-12-28 23:59,20,false,T009"), StandardCharsets.UTF_8);
        startServer();

        ApiClient t1 = login("T001");
        List<CourseView> courses = t1.listCourses();
        assertEquals(1, courses.size()); // 同一位老師、同名的課只建一門
        assertEquals("物件導向程式設計", courses.get(0).course.getName());
        assertEquals(2, courses.get(0).assignmentCount);
        assertEquals(2, courses.get(0).studentCount); // 舊的學生全部加入
        assertEquals(1, login("T009").listCourses().size());

        // 學生跟以前一樣看得到全部作業
        assertEquals(3, login("S001").listAssignments(null).size());

        // 檔案已改成新格式，重新啟動不會再轉一次
        String csv = new String(Files.readAllBytes(dataDir.resolve("assignments.csv")), StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("id,title,courseId,"));
        server.stop();
        startServer();
        assertEquals(2, login("S002").listCourses().size());
        assertEquals(1, login("T001").listCourses().size());
    }

    @Test
    void studentListParsing() {
        assertEquals(Arrays.asList("S001", "S002"),
                AddStudentsDialog.idsFromFile("\uFEFF學號,姓名\r\nS001,陳小明\r\n\"s002\",林小華\r\n\r\n"));
    }
}
