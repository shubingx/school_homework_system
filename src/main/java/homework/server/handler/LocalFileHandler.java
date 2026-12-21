package homework.server.handler;

import com.sun.net.httpserver.HttpExchange;
import homework.server.service.AuthService;
import homework.server.storage.LocalFileStorage;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;

/**
 * 本機儲存模式才會啟用：模擬 S3 Presigned URL。
 *   PUT /files/upload?t=憑證     上傳檔案
 *   GET /files/download?t=憑證   下載檔案
 * 不需要登入 token，因為網址本身帶有簽章憑證（與 S3 Presigned URL 相同概念）。
 */
public class LocalFileHandler extends BaseHandler {
    private final LocalFileStorage storage;

    public LocalFileHandler(AuthService authService, LocalFileStorage storage) {
        super(authService);
        this.storage = storage;
    }

    @Override
    protected Object route(HttpExchange ex, String method, String[] path) throws Exception {
        String token = query(ex).get("t");
        if (path.length == 2 && path[1].equals("upload") && method.equals("PUT")) {
            try (InputStream in = ex.getRequestBody()) {
                storage.receiveUpload(token, in);
            }
            return Collections.singletonMap("ok", true);
        }
        if (path.length == 2 && path[1].equals("download") && method.equals("GET")) {
            Path file = storage.resolveDownload(token);
            ex.getResponseHeaders().set("Content-Type", "application/octet-stream");
            ex.sendResponseHeaders(200, Files.size(file));
            try (OutputStream out = ex.getResponseBody()) {
                Files.copy(file, out);
            }
            return null;
        }
        throw methodNotAllowed();
    }
}
