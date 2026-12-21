package homework.server.storage;

import homework.common.exception.StorageException;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * 把檔案存在 AWS S3（雲端課 F1 物件儲存）。
 * 憑證使用 AWS SDK 的預設來源：在 EC2 上會自動取得 IAM 角色（Learner Lab 的 LabRole）的臨時憑證，
 * 程式碼與設定檔裡都不需要寫任何金鑰（雲端課 G4）。
 * 前端拿到的是 Presigned URL：有時效、只能上傳到指定的 key，學生手上永遠沒有 AWS 金鑰。
 */
public class S3FileStorage implements FileStorage {
    private final String bucket;
    private final S3Client s3;
    private final S3Presigner presigner;

    public S3FileStorage(String bucket, String region) {
        this.bucket = bucket;
        Region r = Region.of(region);
        this.s3 = S3Client.builder().region(r).build();
        this.presigner = S3Presigner.builder().region(r).build();
    }

    /** 啟動時呼叫：確認 bucket 存在、而且目前的 AWS 憑證有權限存取 */
    public void checkAccess() throws StorageException {
        try {
            s3.headBucket(HeadBucketRequest.builder().bucket(bucket).build());
        } catch (SdkException e) {
            throw new StorageException("無法存取 S3 bucket「" + bucket + "」：" + e.getMessage()
                    + "\n請確認 bucket 名稱與區域正確，以及 AWS 憑證還有效"
                    + "（Learner Lab 的臨時憑證約 4 小時就會過期，要重新貼到 ~/.aws/credentials）。", e);
        }
    }

    @Override
    public String createUploadUrl(String key, long contentLength, Duration ttl) throws StorageException {
        try {
            PutObjectRequest put = PutObjectRequest.builder()
                    .bucket(bucket).key(key).contentLength(contentLength).build();
            PutObjectPresignRequest req = PutObjectPresignRequest.builder()
                    .signatureDuration(ttl).putObjectRequest(put).build();
            return presigner.presignPutObject(req).url().toString();
        } catch (SdkException e) {
            throw new StorageException("產生 S3 上傳網址失敗：" + e.getMessage(), e);
        }
    }

    @Override
    public String createDownloadUrl(String key, String fileName, Duration ttl) throws StorageException {
        try {
            String disposition = "attachment; filename*=UTF-8''"
                    + URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
            GetObjectRequest get = GetObjectRequest.builder()
                    .bucket(bucket).key(key).responseContentDisposition(disposition).build();
            GetObjectPresignRequest req = GetObjectPresignRequest.builder()
                    .signatureDuration(ttl).getObjectRequest(get).build();
            return presigner.presignGetObject(req).url().toString();
        } catch (SdkException e) {
            throw new StorageException("產生 S3 下載網址失敗：" + e.getMessage(), e);
        }
    }

    @Override
    public long size(String key) throws StorageException {
        try {
            return s3.headObject(HeadObjectRequest.builder().bucket(bucket).key(key).build()).contentLength();
        } catch (NoSuchKeyException e) {
            return -1;
        } catch (S3Exception e) {
            if (e.statusCode() == 404) return -1;
            throw new StorageException("讀取 S3 檔案資訊失敗：" + e.getMessage(), e);
        } catch (SdkException e) {
            throw new StorageException("讀取 S3 檔案資訊失敗：" + e.getMessage(), e);
        }
    }

    @Override
    public void delete(String key) throws StorageException {
        try {
            s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
        } catch (SdkException e) {
            throw new StorageException("刪除 S3 檔案失敗：" + e.getMessage(), e);
        }
    }
}
