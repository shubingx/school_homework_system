package homework.tools;

import homework.common.JsonUtil;
import homework.common.dto.LoginRequest;
import homework.common.dto.LoginResponse;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * 測試工具專用的「陽春版」API 呼叫器（LoadTest、SecurityCheck 用）。
 *
 * 為什麼不直接用前端的 ApiClient？
 *   - ApiClient 把「申請網址 → 上傳 → 確認」包成一個 submit()，壓力測試想分別量每一步花多久；
 *   - 安全測試要故意送「錯誤的請求」（改網址、改憑證），ApiClient 不允許這樣做。
 * 每個模擬學生各自 new 一個 RawHttp（各自的連線），比較接近真實情況。
 */
public class RawHttp {
    /** 一次 HTTP 請求的結果：狀態碼、內容、花了幾毫秒 */
    public static class Resp {
        public final int status;
        public final String body;
        public final long millis;

        Resp(int status, String body, long millis) {
            this.status = status;
            this.body = body;
            this.millis = millis;
        }

        public boolean ok() {
            return status >= 200 && status < 300;
        }

        /** 錯誤時取出伺服器回傳的訊息（JSON 的 message，或 S3 XML 的 Code） */
        public String errorText() {
            if (body == null || body.isEmpty()) return "HTTP " + status;
            int c = body.indexOf("<Code>");
            if (c >= 0) {
                int e = body.indexOf("</Code>", c);
                if (e > c) return "S3 " + body.substring(c + 6, e);
            }
            try {
                homework.common.dto.ErrorResponse err = JsonUtil.fromJson(body, homework.common.dto.ErrorResponse.class);
                if (err != null && err.message != null) return err.message;
            } catch (RuntimeException ignored) {
                // 不是 JSON
            }
            return body.length() > 80 ? body.substring(0, 80) + "..." : body;
        }
    }

    private final URI base;
    private final HttpClient http;
    private String token;

    public RawHttp(String baseUrl) {
        String url = baseUrl.trim();
        if (!url.startsWith("http://") && !url.startsWith("https://")) url = "http://" + url;
        if (!url.endsWith("/")) url = url + "/";
        this.base = URI.create(url);
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    public void setToken(String token) {
        this.token = token;
    }

    public String getToken() {
        return token;
    }

    /** 登入；成功時記住 token */
    public Resp login(String id, String password) throws IOException, InterruptedException {
        Resp r = json("POST", "api/login", new LoginRequest(id, password));
        if (r.ok()) token = JsonUtil.fromJson(r.body, LoginResponse.class).token;
        return r;
    }

    /** 呼叫後端 JSON API（自動帶上 token） */
    public Resp json(String method, String path, Object body) throws IOException, InterruptedException {
        HttpRequest.BodyPublisher pub = body == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(JsonUtil.toJson(body), StandardCharsets.UTF_8);
        HttpRequest.Builder b = HttpRequest.newBuilder(base.resolve(path))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "application/json; charset=utf-8")
                .method(method, pub);
        if (token != null) b.header("Authorization", "Bearer " + token);
        return send(b.build());
    }

    /** 對上傳網址 PUT 檔案內容（S3 預簽網址或本機模式的 /files/upload） */
    public Resp put(String url, byte[] data) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(base.resolve(url))
                .timeout(Duration.ofMinutes(5))
                .PUT(HttpRequest.BodyPublishers.ofByteArray(data))
                .build();
        return send(req);
    }

    /** 對任意網址 GET（測試「不帶簽章直接讀 S3」用） */
    public Resp get(String url) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(base.resolve(url))
                .timeout(Duration.ofMinutes(5)).GET().build();
        return send(req);
    }

    private Resp send(HttpRequest req) throws IOException, InterruptedException {
        long t0 = System.nanoTime();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        long ms = (System.nanoTime() - t0) / 1_000_000;
        return new Resp(res.statusCode(), res.body(), ms);
    }

    /** 簡單的命令列參數解析：--name value */
    public static String arg(String[] args, String name, String def) {
        for (int i = 0; i < args.length - 1; i++) {
            if (args[i].equalsIgnoreCase("--" + name)) return args[i + 1];
        }
        return def;
    }

    public static boolean flag(String[] args, String name) {
        for (String a : args) {
            if (a.equalsIgnoreCase("--" + name)) return true;
        }
        return false;
    }
}
