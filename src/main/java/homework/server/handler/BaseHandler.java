package homework.server.handler;

import com.google.gson.JsonParseException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import homework.common.JsonUtil;
import homework.common.dto.ErrorResponse;
import homework.common.exception.DeadlinePassedException;
import homework.common.exception.FileTooLargeException;
import homework.common.exception.LoginFailedException;
import homework.common.exception.NotFoundException;
import homework.common.exception.StorageException;
import homework.common.exception.SubmissionException;
import homework.common.exception.TooManyAttemptsException;
import homework.common.exception.UnauthorizedException;
import homework.common.model.Student;
import homework.common.model.Teacher;
import homework.common.model.User;
import homework.server.service.AuthService;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * 所有 API Handler 的父類別（Template Method 設計模式）：
 * 統一處理「例外 → HTTP 狀態碼」與 JSON 輸出，子類別只需要實作 route()。
 * handler 只負責解析請求與回應，商業規則交給 service。
 */
public abstract class BaseHandler implements HttpHandler {
    protected final AuthService authService;

    protected BaseHandler(AuthService authService) {
        this.authService = authService;
    }

    /** 子類別依 HTTP 方法與路徑處理請求，回傳要轉成 JSON 的物件 */
    protected abstract Object route(HttpExchange ex, String method, String[] path) throws Exception;

    @Override
    public final void handle(HttpExchange ex) throws IOException {
        try {
            String[] path = ex.getRequestURI().getPath().replaceAll("^/+|/+$", "").split("/");
            Object result = route(ex, ex.getRequestMethod(), path);
            if (!isResponseSent(ex)) {
                sendJson(ex, 200, result);
            }
        } catch (LoginFailedException e) {
            sendError(ex, 401, e);
        } catch (UnauthorizedException e) {
            sendError(ex, 403, e);
        } catch (NotFoundException e) {
            sendError(ex, 404, e);
        } catch (DeadlinePassedException e) {
            sendError(ex, 409, e);
        } catch (FileTooLargeException e) {
            sendError(ex, 413, e);
        } catch (TooManyAttemptsException e) {
            sendError(ex, 429, e);
        } catch (StorageException e) {
            e.printStackTrace();
            sendError(ex, 500, e);
        } catch (SubmissionException e) {
            sendError(ex, 400, e);
        } catch (JsonParseException | IllegalArgumentException e) {
            sendError(ex, 400, new SubmissionException("請求格式錯誤"));
        } catch (Exception e) {
            e.printStackTrace();
            // 詳細錯誤只印在伺服器的 log，不回傳給使用者（避免洩漏程式內部資訊）
            sendError(ex, 500, new SubmissionException("伺服器發生錯誤，請稍後再試"));
        } finally {
            ex.close();
        }
    }

    // ---------- 給子類別用的工具方法 ----------

    protected User requireUser(HttpExchange ex) throws SubmissionException {
        String header = ex.getRequestHeaders().getFirst("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw new UnauthorizedException("請先登入");
        }
        return authService.authenticate(header.substring(7));
    }

    protected Student requireStudent(HttpExchange ex) throws SubmissionException {
        User u = requireUser(ex);
        if (!(u instanceof Student)) throw new UnauthorizedException("只有學生可以執行此操作");
        return (Student) u;
    }

    protected Teacher requireTeacher(HttpExchange ex) throws SubmissionException {
        User u = requireUser(ex);
        if (!(u instanceof Teacher)) throw new UnauthorizedException("只有教師可以執行此操作");
        return (Teacher) u;
    }

    protected <T> T readJson(HttpExchange ex, Class<T> type) throws IOException, SubmissionException {
        try (InputStream in = ex.getRequestBody()) {
            byte[] body = in.readNBytes(1024 * 1024); // JSON 請求最多 1MB
            T obj = JsonUtil.fromJson(new String(body, StandardCharsets.UTF_8), type);
            if (obj == null) throw new SubmissionException("請求內容是空的");
            return obj;
        }
    }

    protected static Map<String, String> query(HttpExchange ex) {
        Map<String, String> map = new HashMap<>();
        String q = ex.getRequestURI().getRawQuery();
        if (q == null) return map;
        for (String pair : q.split("&")) {
            int i = pair.indexOf('=');
            if (i > 0) {
                map.put(URLDecoder.decode(pair.substring(0, i), StandardCharsets.UTF_8),
                        URLDecoder.decode(pair.substring(i + 1), StandardCharsets.UTF_8));
            }
        }
        return map;
    }

    protected static void sendJson(HttpExchange ex, int status, Object body) throws IOException {
        sendText(ex, status, "application/json; charset=utf-8", JsonUtil.toJson(body));
    }

    protected static void sendText(HttpExchange ex, int status, String contentType, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", contentType);
        // 安全標頭：不要讓瀏覽器猜內容類型（防 XSS）、不要快取含有 token 或個資的回應
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    protected static SubmissionException methodNotAllowed() {
        return new NotFoundException("不支援的請求");
    }

    private static void sendError(HttpExchange ex, int status, SubmissionException e) throws IOException {
        if (isResponseSent(ex)) return;
        sendJson(ex, status, new ErrorResponse(e.getClass().getSimpleName(), e.getMessage()));
    }

    private static boolean isResponseSent(HttpExchange ex) {
        return ex.getResponseCode() != -1;
    }
}
