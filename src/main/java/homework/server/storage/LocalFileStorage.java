package homework.server.storage;

import homework.common.exception.FileTooLargeException;
import homework.common.exception.StorageException;
import homework.common.exception.SubmissionException;
import homework.common.exception.UnauthorizedException;
import homework.server.service.TokenSigner;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;

/**
 * 把檔案存在伺服器本機資料夾（預設 data/storage），資料夾結構與 S3 key 相同。
 * 產生的網址是「/files/upload?t=簽章憑證」，模擬 S3 Presigned URL 的效果：
 * 有時效、只能操作指定的檔案，且無法偽造。
 */
public class LocalFileStorage implements FileStorage {
    private final Path root;
    private final TokenSigner signer;
    private final Clock clock;

    public LocalFileStorage(Path root, TokenSigner signer, Clock clock) {
        this.root = root.toAbsolutePath().normalize();
        this.signer = signer;
        this.clock = clock;
    }

    @Override
    public String createUploadUrl(String key, long contentLength, Duration ttl) {
        long exp = clock.instant().plus(ttl).getEpochSecond();
        return "/files/upload?t=" + encode(signer.sign("PUT|" + exp + "|" + contentLength + "|" + key));
    }

    @Override
    public String createDownloadUrl(String key, String fileName, Duration ttl) {
        long exp = clock.instant().plus(ttl).getEpochSecond();
        return "/files/download?t=" + encode(signer.sign("GET|" + exp + "|0|" + key));
    }

    @Override
    public long size(String key) throws StorageException {
        try {
            Path p = resolve(key);
            return Files.isRegularFile(p) ? Files.size(p) : -1;
        } catch (IOException e) {
            throw new StorageException("讀取檔案資訊失敗：" + e.getMessage(), e);
        }
    }

    @Override
    public void delete(String key) throws StorageException {
        try {
            Path p = resolve(key);
            Files.deleteIfExists(p);
            removeEmptyParents(p.getParent());
        } catch (IOException e) {
            throw new StorageException("檔案刪除失敗：" + e.getMessage(), e);
        }
    }

    /** 由 LocalFileHandler 呼叫：驗證上傳網址後把收到的資料寫入檔案 */
    public void receiveUpload(String token, InputStream body) throws SubmissionException {
        String[] p = verify(token, "PUT");
        long allowed = Long.parseLong(p[2]);
        Path target = resolve(p[3]);
        try {
            Files.createDirectories(target.getParent());
            Path tmp = Files.createTempFile(target.getParent(), "upload-", ".part");
            try {
                long written = copyWithLimit(body, tmp, allowed);
                if (written != allowed) {
                    throw new SubmissionException("上傳的檔案大小與申請時不符");
                }
                // ATOMIC_MOVE：同一個檔案同時被上傳兩次時，也不會出現「刪到一半」的競爭問題
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(tmp);
            }
        } catch (IOException e) {
            throw new StorageException("檔案寫入失敗：" + e.getMessage(), e);
        }
    }

    /** 由 LocalFileHandler 呼叫：驗證下載網址，回傳要送出的檔案 */
    public Path resolveDownload(String token) throws SubmissionException {
        String[] p = verify(token, "GET");
        Path file = resolve(p[3]);
        if (!Files.isRegularFile(file)) {
            throw new StorageException("檔案不存在", null);
        }
        return file;
    }


    private long copyWithLimit(InputStream in, Path target, long limit) throws IOException, SubmissionException {
        long total = 0;
        byte[] buf = new byte[64 * 1024];
        try (OutputStream out = Files.newOutputStream(target)) {
            int n;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > limit) {
                    throw new FileTooLargeException("上傳的資料超過申請的大小");
                }
                out.write(buf, 0, n);
            }
        }
        return total;
    }

    /** 驗證簽章與期限，回傳 [方法, 期限, 大小, key] */
    private String[] verify(String token, String method) throws UnauthorizedException {
        String[] p = signer.verify(token).split("\\|", 4);
        if (p.length != 4 || !p[0].equals(method)) {
            throw new UnauthorizedException("網址不正確");
        }
        if (clock.instant().getEpochSecond() > Long.parseLong(p[1])) {
            throw new UnauthorizedException("網址已過期，請重新操作");
        }
        return p;
    }

    /** 刪檔後順便把變成空的資料夾刪掉（S3 沒有資料夾的概念，所以只有本機模式需要） */
    private void removeEmptyParents(Path dir) {
        while (dir != null && dir.startsWith(root) && !dir.equals(root)) {
            try {
                Files.delete(dir);
            } catch (IOException e) {
                return; // 資料夾裡還有東西（或已經不存在），停止往上刪
            }
            dir = dir.getParent();
        }
    }

    /** 防止 key 含有 ".." 跳出儲存資料夾 */
    private Path resolve(String key) throws StorageException {
        Path p = root.resolve(key).normalize();
        if (!p.startsWith(root)) {
            throw new StorageException("不合法的檔案路徑：" + key, null);
        }
        return p;
    }

    private static String encode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
