package homework.tools;

import homework.common.model.Assignment;
import homework.common.model.Course;
import homework.common.model.Role;
import homework.common.model.User;
import homework.server.repository.CsvRepository;
import homework.server.repository.DataSet;
import homework.server.service.PasswordUtil;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Iterator;

/**
 * 產生壓力測試用的資料（直接寫進 CSV，不經過 API）。
 *
 * 為什麼不用「註冊」API 建帳號？後端有防灌帳號機制：同一個 IP 一小時只能註冊 5 個，
 * 這是故意的安全設計，所以測試資料改成由這支程式直接寫進資料夾。
 *
 * 會建立：
 *   - 教師 LTTEACHER
 *   - 學生 LT0001 ～ LT0200（數量可調），密碼都是 Load1234
 *   - 課程 CLOAD「壓力測試課程」，所有測試學生都已加入；作業 ALOAD，3 天後截止、上限 20 MB
 *   - 課程 CLOADX「越權測試課程」，沒有任何學生；作業 ALOADX（SecurityCheck 用來測「沒修的課不能交」）
 * 重複執行不會重複建立；加 --clean 則把上面這些全部刪掉（真正的資料不受影響）。
 *
 * 執行（伺服器開著也可以跑，CSV 有上鎖）：
 *   java -cp campus-submit.jar homework.tools.SeedData --data-dir data-loadtest --students 200
 *   java -cp campus-submit.jar homework.tools.SeedData --data-dir data-loadtest --clean
 */
public class SeedData {
    public static final String PREFIX = "LT";
    public static final String TEACHER = "LTTEACHER";
    public static final String COURSE = "CLOAD";
    public static final String COURSE_X = "CLOADX";
    public static final String ASSIGNMENT = "ALOAD";
    public static final String ASSIGNMENT_X = "ALOADX";
    public static final String DEFAULT_PASSWORD = "Load1234";

    public static void main(String[] args) throws Exception {
        String dataDir = RawHttp.arg(args, "data-dir", System.getenv().getOrDefault("DATA_DIR", "data"));
        int students = Integer.parseInt(RawHttp.arg(args, "students", "200"));
        String password = RawHttp.arg(args, "password", DEFAULT_PASSWORD);
        Path dir = Paths.get(dataDir).toAbsolutePath();
        CsvRepository repo = new CsvRepository(dir);

        if (RawHttp.flag(args, "clean")) {
            int removed = clean(repo);
            System.out.println("已從 " + dir + " 刪除測試資料，共 " + removed + " 筆。");
            System.out.println("（S3 上的測試檔案在 submissions/ALOAD/ 底下，要省空間可以到 S3 主控台整個資料夾刪掉。）");
            return;
        }
        if (students < 1 || students > 9999) {
            System.err.println("--students 需介於 1～9999");
            System.exit(1);
        }

        // 所有測試帳號共用同一份雜湊（雜湊裡含鹽，驗證時照樣正確），
        // 否則每個帳號都要算 60 萬次 PBKDF2，建 1000 個帳號要等好幾分鐘。
        System.out.println("計算密碼雜湊中（約 1 秒）...");
        String hash = PasswordUtil.hash(password);
        ZoneId zone = ZoneId.of(System.getenv().getOrDefault("APP_TIMEZONE", "Asia/Taipei"));
        LocalDateTime due = LocalDateTime.now(zone).plusDays(3).withHour(23).withMinute(59).withSecond(0).withNano(0);

        int[] added = repo.transaction(data -> {
            int n = 0;
            if (!data.users.containsKey(TEACHER)) {
                data.users.put(TEACHER, User.create(TEACHER, "壓測老師", Role.TEACHER, hash));
                n++;
            }
            for (int i = 1; i <= students; i++) {
                String id = studentId(i);
                if (!data.users.containsKey(id)) {
                    data.users.put(id, User.create(id, "測試學生" + i, Role.STUDENT, hash));
                    n++;
                }
                data.enrollments.add(DataSet.enrollKey(COURSE, id));
            }
            data.courses.putIfAbsent(COURSE, new Course(COURSE, "壓力測試課程", TEACHER, ""));
            data.courses.putIfAbsent(COURSE_X, new Course(COURSE_X, "越權測試課程", TEACHER, ""));
            // 作業每次都重設截止時間，避免隔幾天再測時已經截止
            data.assignments.put(ASSIGNMENT, new Assignment(ASSIGNMENT, "壓力測試作業", COURSE,
                    "壓力測試用，可隨時刪除", due, 20, false, TEACHER));
            data.assignments.put(ASSIGNMENT_X, new Assignment(ASSIGNMENT_X, "越權測試作業", COURSE_X,
                    "學生不應該能繳交這份作業", due, 20, false, TEACHER));
            data.markUsersChanged();
            data.markCoursesChanged();
            data.markEnrollmentsChanged();
            data.markAssignmentsChanged();
            return new int[]{n, data.users.size()};
        });

        System.out.println("完成！資料夾：" + dir);
        System.out.println("  新增帳號 " + added[0] + " 個（資料夾內共 " + added[1] + " 個帳號）");
        System.out.println("  學生帳號 " + studentId(1) + " ～ " + studentId(students) + "，教師 " + TEACHER
                + "，密碼都是 " + password);
        System.out.println("  課程 " + COURSE + "（作業 " + ASSIGNMENT + "，" + due + " 截止）");
        System.out.println("  課程 " + COURSE_X + "（作業 " + ASSIGNMENT_X + "，沒有學生，給越權測試用）");
    }

    /** 第 i 個測試學生的帳號：LT0001、LT0002… */
    public static String studentId(int i) {
        return String.format("%s%04d", PREFIX, i);
    }

    private static int clean(CsvRepository repo) throws Exception {
        return repo.transaction(data -> {
            int n = 0;
            for (Iterator<String> it = data.users.keySet().iterator(); it.hasNext(); ) {
                String id = it.next();
                if (id.equals(TEACHER) || id.matches(PREFIX + "\\d{4}")) {
                    it.remove();
                    n++;
                }
            }
            n += data.courses.remove(COURSE) != null ? 1 : 0;
            n += data.courses.remove(COURSE_X) != null ? 1 : 0;
            n += data.assignments.remove(ASSIGNMENT) != null ? 1 : 0;
            n += data.assignments.remove(ASSIGNMENT_X) != null ? 1 : 0;
            int before = data.enrollments.size() + data.submissions.size();
            data.enrollments.removeIf(e -> e.startsWith(COURSE + "|") || e.startsWith(COURSE_X + "|"));
            data.submissions.values().removeIf(s ->
                    s.getAssignmentId().equals(ASSIGNMENT) || s.getAssignmentId().equals(ASSIGNMENT_X));
            data.grades.values().removeIf(g ->
                    g.getAssignmentId().equals(ASSIGNMENT) || g.getAssignmentId().equals(ASSIGNMENT_X));
            n += before - data.enrollments.size() - data.submissions.size();
            data.markUsersChanged();
            data.markCoursesChanged();
            data.markEnrollmentsChanged();
            data.markAssignmentsChanged();
            data.markSubmissionsChanged();
            data.markGradesChanged();
            return n;
        });
    }
}
