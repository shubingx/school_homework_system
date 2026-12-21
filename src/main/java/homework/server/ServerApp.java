package homework.server;

import com.sun.net.httpserver.HttpServer;
import homework.common.dto.AssignmentForm;
import homework.common.exception.SubmissionException;
import homework.common.model.Assignment;
import homework.common.model.Course;
import homework.common.model.Role;
import homework.common.model.Student;
import homework.common.model.Teacher;
import homework.common.model.User;
import homework.server.handler.AssignmentHandler;
import homework.server.handler.CourseHandler;
import homework.server.handler.HealthHandler;
import homework.server.handler.LocalFileHandler;
import homework.server.handler.LoginHandler;
import homework.server.handler.SubmissionHandler;
import homework.server.repository.CsvRepository;
import homework.server.repository.DataSet;
import homework.server.service.AssignmentService;
import homework.server.service.AuthService;
import homework.server.service.CourseService;
import homework.server.service.GradeService;
import homework.server.service.PasswordUtil;
import homework.server.service.SubmissionService;
import homework.server.service.TokenSigner;
import homework.server.storage.FileStorage;
import homework.server.storage.LocalFileStorage;
import homework.server.storage.S3FileStorage;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 把 repository、storage、service、handler 組裝起來並啟動 HttpServer */
public class ServerApp {
    private final HttpServer server;
    private final ExecutorService executor;

    public ServerApp(ServerConfig config, Clock clock) throws IOException, SubmissionException {
        Path dataDir = Paths.get(config.dataDir);
        CsvRepository repository = new CsvRepository(dataDir);
        TokenSigner signer = new TokenSigner(config.tokenSecret);
        if (config.tokenSecret == null) {
            System.out.println("[提醒] 未設定 TOKEN_SECRET，使用隨機密鑰：重啟後需重新登入，多台伺服器時請務必設定。");
        } else if (config.tokenSecret.length() < 32) {
            System.out.println("[警告] TOKEN_SECRET 太短（少於 32 個字元），容易被暴力猜出，請換成更長的隨機字串。");
        }

        // 依設定選擇儲存方式：這裡是唯一需要知道「實際用哪一種」的地方（多型）
        FileStorage storage;
        LocalFileStorage localStorage = null;
        if ("s3".equalsIgnoreCase(config.storage)) {
            if (config.s3Bucket == null) {
                throw new IllegalArgumentException("檔案預設存到 AWS S3，請先設定環境變數 S3_BUCKET（bucket 名稱）。"
                        + "沒有 AWS 只想在自己電腦測試的話，請設定 STORAGE=local（或執行 run-server-local.bat）。");
            }
            S3FileStorage s3 = new S3FileStorage(config.s3Bucket, config.awsRegion);
            s3.checkAccess(); // 一啟動就確認連得到 bucket，憑證過期或名稱打錯時馬上知道
            storage = s3;
            System.out.println("檔案儲存：AWS S3 bucket " + config.s3Bucket + "（" + config.awsRegion + "）");
        } else if ("local".equalsIgnoreCase(config.storage)) {
            localStorage = new LocalFileStorage(dataDir.resolve("storage"), signer, clock);
            storage = localStorage;
            System.out.println("檔案儲存：本機資料夾 " + dataDir.resolve("storage").toAbsolutePath() + "（開發模式）");
        } else {
            throw new IllegalArgumentException("STORAGE 只能是 s3 或 local，目前是：" + config.storage);
        }

        upgradeLegacyPasswords(repository);
        migrateLegacyCourses(repository);
        AuthService authService = new AuthService(repository, signer, clock, config.teacherCode);
        AssignmentService assignmentService = new AssignmentService(repository, storage, clock);
        SubmissionService submissionService = new SubmissionService(repository, storage, signer, clock);
        CourseService courseService = new CourseService(repository, clock);
        GradeService gradeService = new GradeService(repository, clock);
        seedDemoDataIfEmpty(repository, clock);

        server = HttpServer.create(new InetSocketAddress(config.port), 0);
        server.createContext("/health", new HealthHandler());
        LoginHandler accountHandler = new LoginHandler(authService, config.trustProxy);
        server.createContext("/api/login", accountHandler);
        server.createContext("/api/register", accountHandler);
        server.createContext("/api/logout", accountHandler);
        server.createContext("/api/password", accountHandler);
        server.createContext("/api/courses", new CourseHandler(authService, courseService));
        server.createContext("/api/assignments", new AssignmentHandler(authService, assignmentService, gradeService));
        server.createContext("/api/submissions", new SubmissionHandler(authService, submissionService));
        if (localStorage != null) {
            server.createContext("/files", new LocalFileHandler(authService, localStorage));
        }
        // 多執行緒處理請求，尖峰時才能同時服務多位學生
        executor = Executors.newFixedThreadPool(32);
        server.setExecutor(executor);
    }

    public void start() {
        server.start();
    }

    public void stop() {
        server.stop(0);
        executor.shutdownNow();
    }

    public int getPort() {
        return server.getAddress().getPort();
    }

    /** 第一次啟動（沒有任何帳號）時，建立示範帳號、課程與「作業一」 */
    private static void seedDemoDataIfEmpty(CsvRepository repository, Clock clock) throws SubmissionException {
        boolean empty = repository.transaction(data -> {
            if (!data.users.isEmpty()) return false;
            // 每個帳號各算一次雜湊：鹽不同，所以即使密碼都是 1234，存起來也完全不一樣
            add(data.users, User.create("T001", "王老師", Role.TEACHER, PasswordUtil.hash("1234")));
            add(data.users, User.create("S001", "陳小明", Role.STUDENT, PasswordUtil.hash("1234")));
            add(data.users, User.create("S002", "林小華", Role.STUDENT, PasswordUtil.hash("1234")));
            add(data.users, User.create("S003", "張小美", Role.STUDENT, PasswordUtil.hash("1234")));
            data.markUsersChanged();
            // 示範課程 C001，三位學生都已加入
            data.courses.put("C001", new Course("C001", "物件導向程式設計", "T001", ""));
            for (String sid : new String[]{"S001", "S002", "S003"}) {
                data.enrollments.add(DataSet.enrollKey("C001", sid));
            }
            data.markCoursesChanged();
            data.markEnrollmentsChanged();
            return true;
        });
        if (!empty) return;
        AssignmentForm f = new AssignmentForm();
        f.title = "作業一：Java 物件導向練習";
        f.courseId = "C001";
        f.description = "請上傳程式碼壓縮檔（.zip）。";
        f.dueTime = LocalDateTime.now(clock).plusDays(7).withHour(23).withMinute(59);
        f.maxSizeMb = 20;
        f.allowLate = false;
        Teacher teacher = new Teacher("T001", "王老師", null);
        new AssignmentService(repository, null, clock).create(teacher, f);
        System.out.println("已建立示範資料：T001（教師）、S001～S003（學生），密碼 1234；課程 C001");
    }

    /**
     * 舊版的 users.csv 存的是沒加鹽的 SHA-256，資料外洩時很容易被破解。
     * 伺服器啟動時把它們全部包一層 PBKDF2（不需要知道原本的密碼），使用者下次登入時再換成新格式。
     */
    private static void upgradeLegacyPasswords(CsvRepository repository) throws SubmissionException {
        int count = repository.transaction(data -> {
            int n = 0;
            for (User u : data.users.values()) {
                if (PasswordUtil.isLegacySha256(u.getPasswordHash())) {
                    u.setPasswordHash(PasswordUtil.upgradeLegacy(u.getPasswordHash()));
                    n++;
                }
            }
            if (n > 0) data.markUsersChanged();
            return n;
        });
        if (count > 0) System.out.println("已將 " + count + " 個舊格式（SHA-256）密碼升級為 PBKDF2 加鹽雜湊。");
    }

    /**
     * 舊版沒有「課程」資料，作業的課程欄位只是一段文字（例如「雲端運算」）。
     * 伺服器啟動時自動轉換：依「老師 + 課程名稱」建立課程，把作業掛到課程底下，
     * 並把目前所有學生加進這些課程（舊版每個學生都看得到所有作業，轉換後維持一樣）。
     * 轉換完成後 assignments.csv 第 3 欄就變成課程編號，下次啟動不會再轉一次。
     */
    private static void migrateLegacyCourses(CsvRepository repository) throws SubmissionException {
        int count = repository.transaction(data -> {
            Map<String, Course> created = new LinkedHashMap<>(); // 「老師|課程名稱」→ 新建立的課程
            for (Assignment a : data.assignments.values()) {
                if (data.courses.containsKey(a.getCourseId())) continue; // 已經是新格式
                String name = a.getCourseId() == null || a.getCourseId().trim().isEmpty()
                        ? "未分類課程" : a.getCourseId().trim();
                Course c = created.get(a.getTeacherId() + "|" + name);
                if (c == null) {
                    c = new Course(CourseService.nextId(data), name, a.getTeacherId(), "");
                    data.courses.put(c.getId(), c);
                    created.put(a.getTeacherId() + "|" + name, c);
                }
                a.setCourseId(c.getId());
                a.setCourseName(c.getName());
            }
            if (created.isEmpty()) return 0;
            for (Course c : created.values()) {
                for (User u : data.users.values()) {
                    if (u instanceof Student) data.enrollments.add(DataSet.enrollKey(c.getId(), u.getId()));
                }
            }
            data.markCoursesChanged();
            data.markEnrollmentsChanged();
            data.markAssignmentsChanged();
            return created.size();
        });
        if (count > 0) {
            System.out.println("已把舊版作業轉換成課程制：建立了 " + count + " 門課程，目前所有學生都已加入。"
                    + "之後可在教師畫面的「課程管理」調整名單。");
        }
    }

    private static void add(Map<String, User> users, User u) {
        users.put(u.getId(), u);
    }
}
