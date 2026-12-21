package homework.client.api;

import com.google.gson.reflect.TypeToken;
import homework.common.JsonUtil;
import homework.common.dto.AssignmentForm;
import homework.common.dto.CourseForm;
import homework.common.dto.CourseMember;
import homework.common.dto.CourseView;
import homework.common.dto.EnrollRequest;
import homework.common.dto.EnrollResult;
import homework.common.dto.JoinRequest;
import homework.common.dto.ChangePasswordRequest;
import homework.common.dto.RegisterRequest;
import homework.common.dto.AssignmentView;
import homework.common.dto.ConfirmRequest;
import homework.common.dto.DownloadUrlResponse;
import homework.common.dto.ErrorResponse;
import homework.common.dto.GradeForm;
import homework.common.dto.LoginRequest;
import homework.common.dto.LoginResponse;
import homework.common.dto.RosterEntry;
import homework.common.dto.UploadUrlRequest;
import homework.common.dto.UploadUrlResponse;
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
import homework.common.model.Course;
import homework.common.model.Grade;
import homework.common.model.Student;
import homework.common.model.Submission;
import homework.common.model.Submittable;
import homework.common.model.User;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.List;

/**
 * 前端呼叫後端 API 的唯一入口（Java 11 內建的 java.net.http.HttpClient）。
 * 畫面（ui 套件）只呼叫這個類別的方法，不直接碰 HTTP 或 AWS。
 * 實作 Submittable 介面：submit() 內部完成「申請網址 → 上傳 → 確認」三個步驟。
 */
public class ApiClient implements Submittable<Path> {
    private final URI baseUri;
    private final HttpClient http;
    private String token;
    private User currentUser;

    public ApiClient(String baseUrl) {
        String url = baseUrl.trim();
        if (!url.startsWith("http://") && !url.startsWith("https://")) url = "http://" + url;
        if (!url.endsWith("/")) url = url + "/";
        this.baseUri = URI.create(url);
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    // ---------- 登入 ----------

    /** 登入成功後回傳 Student 或 Teacher 物件（前端的 User 不含密碼） */
    public User login(String id, String password) throws SubmissionException {
        LoginResponse res = sendJson("POST", "api/login", new LoginRequest(id, password), LoginResponse.class);
        return onLoggedIn(res);
    }

    /** 註冊新帳號；成功後直接是登入狀態。teacherCode 留空代表註冊學生 */
    public User register(String id, String name, String password, String teacherCode) throws SubmissionException {
        LoginResponse res = sendJson("POST", "api/register",
                new RegisterRequest(id, name, password, teacherCode), LoginResponse.class);
        return onLoggedIn(res);
    }

    /** 修改密碼；其他裝置會被登出，這個視窗換成新的 token 繼續使用 */
    public void changePassword(String oldPassword, String newPassword) throws SubmissionException {
        LoginResponse res = sendJson("POST", "api/password",
                new ChangePasswordRequest(oldPassword, newPassword), LoginResponse.class);
        this.token = res.token;
    }

    /** 登出：通知伺服器讓 token 失效，並清掉本機的 token */
    public void logout() {
        try {
            if (token != null) sendJson("POST", "api/logout", null, Object.class);
        } catch (SubmissionException ignored) {
            // 連不上伺服器也沒關係，本機一樣清掉
        } finally {
            token = null;
            currentUser = null;
        }
    }

    private User onLoggedIn(LoginResponse res) {
        this.token = res.token;
        this.currentUser = User.create(res.id, res.name, res.role, null);
        return currentUser;
    }

    /** 連線的伺服器是否沒有加密（http:// 而且不是本機）：密碼會以明文在網路上傳送 */
    public boolean isInsecureRemote() {
        String host = baseUri.getHost() == null ? "" : baseUri.getHost();
        return "http".equalsIgnoreCase(baseUri.getScheme())
                && !host.equals("localhost") && !host.equals("127.0.0.1") && !host.equals("::1");
    }

    public User getCurrentUser() {
        return currentUser;
    }

    // ---------- 作業 ----------

    public List<AssignmentView> listAssignments(String keyword) throws SubmissionException {
        return listAssignments(keyword, null);
    }

    /** courseId 不是 null 時只列出這門課的作業 */
    public List<AssignmentView> listAssignments(String keyword, String courseId) throws SubmissionException {
        StringBuilder path = new StringBuilder("api/assignments?");
        if (keyword != null && !keyword.trim().isEmpty()) {
            path.append("q=").append(URLEncoder.encode(keyword.trim(), StandardCharsets.UTF_8)).append('&');
        }
        if (courseId != null && !courseId.isEmpty()) {
            path.append("course=").append(URLEncoder.encode(courseId, StandardCharsets.UTF_8));
        }
        return sendJson("GET", path.toString(), null, new TypeToken<List<AssignmentView>>() { }.getType());
    }

    public Assignment createAssignment(AssignmentForm form) throws SubmissionException {
        return sendJson("POST", "api/assignments", form, Assignment.class);
    }

    public Assignment updateAssignment(String id, AssignmentForm form) throws SubmissionException {
        return sendJson("PUT", "api/assignments/" + id, form, Assignment.class);
    }

    public void deleteAssignment(String id) throws SubmissionException {
        sendJson("DELETE", "api/assignments/" + id, null, Object.class);
    }

    public List<RosterEntry> roster(String assignmentId) throws SubmissionException {
        return sendJson("GET", "api/assignments/" + assignmentId + "/roster", null,
                new TypeToken<List<RosterEntry>>() { }.getType());
    }

    /** 評分（或修改分數）：score 0～100，comment 可以是空的 */
    public Grade grade(String assignmentId, String studentId, int score, String comment) throws SubmissionException {
        return sendJson("PUT", "api/assignments/" + assignmentId + "/grades/" + studentId,
                new GradeForm(score, comment), Grade.class);
    }

    /** 清除成績，讓學生可以重交 */
    public void removeGrade(String assignmentId, String studentId) throws SubmissionException {
        sendJson("DELETE", "api/assignments/" + assignmentId + "/grades/" + studentId, null, Object.class);
    }

    /** 匯出繳交名單 CSV 並存到 target */
    public void exportCsv(String assignmentId, Path target) throws SubmissionException {
        HttpResponse<byte[]> res = send(authorized(baseUri.resolve("api/assignments/" + assignmentId + "/export"))
                .GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        checkError(res.statusCode(), new String(res.body(), StandardCharsets.UTF_8));
        try {
            Files.write(target, res.body());
        } catch (IOException e) {
            throw new StorageException("無法寫入檔案：" + e.getMessage(), e);
        }
    }

    // ---------- 課程 ----------

    /** 教師：自己開的課；學生：自己修的課 */
    public List<CourseView> listCourses() throws SubmissionException {
        return sendJson("GET", "api/courses", null, new TypeToken<List<CourseView>>() { }.getType());
    }

    public Course createCourse(String name) throws SubmissionException {
        return sendJson("POST", "api/courses", new CourseForm(name), Course.class);
    }

    public Course renameCourse(String courseId, String name) throws SubmissionException {
        return sendJson("PUT", "api/courses/" + courseId, new CourseForm(name), Course.class);
    }

    public void deleteCourse(String courseId) throws SubmissionException {
        sendJson("DELETE", "api/courses/" + courseId, null, Object.class);
    }

    public List<CourseMember> courseMembers(String courseId) throws SubmissionException {
        return sendJson("GET", "api/courses/" + courseId + "/students", null,
                new TypeToken<List<CourseMember>>() { }.getType());
    }

    /** 所有學生帳號，enrolled 標出誰已經在這門課裡（給老師勾選） */
    public List<CourseMember> courseCandidates(String courseId) throws SubmissionException {
        return sendJson("GET", "api/courses/" + courseId + "/candidates", null,
                new TypeToken<List<CourseMember>>() { }.getType());
    }

    /** 把學生加入課程，可以一次給很多個學號（匯入名單） */
    public EnrollResult addStudents(String courseId, List<String> studentIds) throws SubmissionException {
        return sendJson("POST", "api/courses/" + courseId + "/students",
                new EnrollRequest(studentIds), EnrollResult.class);
    }

    public void removeStudent(String courseId, String studentId) throws SubmissionException {
        sendJson("DELETE", "api/courses/" + courseId + "/students/"
                + URLEncoder.encode(studentId, StandardCharsets.UTF_8), null, Object.class);
    }

    /** 開啟（或換新）課程代碼，回傳的 Course 裡有新代碼 */
    public Course openJoinCode(String courseId) throws SubmissionException {
        return sendJson("POST", "api/courses/" + courseId + "/join-code", null, Course.class);
    }

    public Course closeJoinCode(String courseId) throws SubmissionException {
        return sendJson("DELETE", "api/courses/" + courseId + "/join-code", null, Course.class);
    }

    /** 學生輸入課程代碼加入課程 */
    public CourseView joinCourse(String code) throws SubmissionException {
        return sendJson("POST", "api/courses/join", new JoinRequest(code), CourseView.class);
    }

    // ---------- 繳交 ----------

    /**
     * 繳交作業（Submittable 介面）：
     *   1. 跟後端申請上傳網址（後端檢查截止時間與檔案大小）
     *   2. 直接把檔案 PUT 到上傳網址（S3 模式下檔案不經過後端）
     *   3. 通知後端上傳完成，寫入繳交紀錄
     */
    @Override
    public Submission submit(Student student, Assignment assignment, Path file) throws SubmissionException {
        long size;
        try {
            size = Files.size(file);
        } catch (IOException e) {
            throw new StorageException("無法讀取檔案：" + e.getMessage(), e);
        }
        UploadUrlRequest req = new UploadUrlRequest();
        req.assignmentId = assignment.getId();
        req.fileName = file.getFileName().toString();
        req.fileSize = size;
        UploadUrlResponse url = sendJson("POST", "api/submissions/upload-url", req, UploadUrlResponse.class);

        try {
            HttpRequest put = HttpRequest.newBuilder(baseUri.resolve(url.uploadUrl))
                    .timeout(Duration.ofMinutes(10))
                    .PUT(HttpRequest.BodyPublishers.ofFile(file))
                    .build();
            HttpResponse<String> res = send(put, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() >= 300) {
                checkError(res.statusCode(), res.body());
                throw new StorageException("上傳失敗（HTTP " + res.statusCode() + "）", null);
            }
        } catch (java.io.FileNotFoundException e) {
            throw new StorageException("找不到檔案：" + file, e);
        }

        return sendJson("POST", "api/submissions/confirm", new ConfirmRequest(url.ticket), Submission.class);
    }

    @Override
    public void withdraw(Student student, Assignment assignment) throws SubmissionException {
        sendJson("DELETE", "api/submissions/" + assignment.getId(), null, Object.class);
    }

    public List<Submission> mySubmissions() throws SubmissionException {
        return sendJson("GET", "api/submissions/mine", null, new TypeToken<List<Submission>>() { }.getType());
    }

    /** 下載繳交的檔案到 target */
    public void download(String assignmentId, String studentId, Path target) throws SubmissionException {
        DownloadUrlResponse url = sendJson("GET",
                "api/submissions/" + assignmentId + "/" + studentId + "/download", null, DownloadUrlResponse.class);
        HttpRequest get = HttpRequest.newBuilder(baseUri.resolve(url.downloadUrl))
                .timeout(Duration.ofMinutes(10)).GET().build();
        Path tmp = target.resolveSibling(target.getFileName() + ".download");
        HttpResponse<Path> res = send(get, HttpResponse.BodyHandlers.ofFile(tmp));
        try {
            if (res.statusCode() >= 300) {
                String body = Files.readString(tmp);
                Files.deleteIfExists(tmp);
                checkError(res.statusCode(), body);
                throw new StorageException("下載失敗（HTTP " + res.statusCode() + "）", null);
            }
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new StorageException("無法寫入檔案：" + e.getMessage(), e);
        }
    }

    // ---------- HTTP 共用方法 ----------

    private <T> T sendJson(String method, String path, Object body, java.lang.reflect.Type type)
            throws SubmissionException {
        HttpRequest.BodyPublisher publisher = body == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(JsonUtil.toJson(body), StandardCharsets.UTF_8);
        HttpRequest req = authorized(baseUri.resolve(path))
                .header("Content-Type", "application/json; charset=utf-8")
                .method(method, publisher)
                .build();
        HttpResponse<String> res = send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        checkError(res.statusCode(), res.body());
        return JsonUtil.fromJson(res.body(), type);
    }

    private HttpRequest.Builder authorized(URI uri) {
        HttpRequest.Builder b = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30));
        if (token != null) b.header("Authorization", "Bearer " + token);
        return b;
    }

    private <T> HttpResponse<T> send(HttpRequest req, HttpResponse.BodyHandler<T> handler)
            throws SubmissionException {
        try {
            return http.send(req, handler);
        } catch (IOException e) {
            throw new StorageException("無法連線到伺服器（" + baseUri + "）：" + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SubmissionException("操作已取消");
        }
    }

    /** 後端回傳錯誤時，依 type 重建成相同種類的例外，畫面就能用 catch 分別處理 */
    private static void checkError(int status, String body) throws SubmissionException {
        if (status < 300) return;
        ErrorResponse err = null;
        try {
            err = JsonUtil.fromJson(body, ErrorResponse.class);
        } catch (RuntimeException ignored) {
            // 不是 JSON（例如 S3 回傳的 XML 錯誤）
        }
        if (err == null || err.message == null) {
            throw new SubmissionException("伺服器回應錯誤（HTTP " + status + "）");
        }
        String type = err.type == null ? "" : err.type;
        switch (type) {
            case "LoginFailedException": throw new LoginFailedException(err.message);
            case "TooManyAttemptsException": throw new TooManyAttemptsException(err.message);
            case "ValidationException": throw new ValidationException(err.message);
            case "UnauthorizedException": throw new UnauthorizedException(err.message);
            case "NotFoundException": throw new NotFoundException(err.message);
            case "DeadlinePassedException": throw new DeadlinePassedException(err.message);
            case "FileTooLargeException": throw new FileTooLargeException(err.message);
            case "StorageException": throw new StorageException(err.message, null);
            default: throw new SubmissionException(err.message);
        }
    }
}
