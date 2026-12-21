package homework.server.storage;

import homework.common.exception.StorageException;

import java.time.Duration;

/**
 * 檔案儲存介面。後端只依賴這個介面，實際存哪裡由實作類別決定（介面 + 多型）：
 *   LocalFileStorage：存在伺服器的資料夾，網址指向本伺服器的 /files/ 路由（開發、Java 課展示用）
 *   S3FileStorage   ：存在 AWS S3，網址是 S3 的 Presigned URL（雲端課部署用）
 *
 * 不論哪一種，前端拿到網址後都是直接 PUT / GET，所以前端程式完全不用改。
 * key 的格式：submissions/{作業ID}/{學號}/{這次上傳的隨機編號}/{檔名}
 */
public interface FileStorage {
    /** 產生一個有時效的上傳網址，只能上傳指定大小的檔案到指定 key */
    String createUploadUrl(String key, long contentLength, Duration ttl) throws StorageException;

    /** 產生一個有時效的下載網址 */
    String createDownloadUrl(String key, String fileName, Duration ttl) throws StorageException;

    /** 檔案大小（bytes），不存在回傳 -1；用來確認學生真的上傳完成 */
    long size(String key) throws StorageException;

    /** 刪除檔案；不存在不算錯誤 */
    void delete(String key) throws StorageException;

    /**
     * 刪除檔案，失敗時只記在 log、不丟例外。
     * 用在「紀錄已經刪掉／換掉之後」清理舊檔：這時刪檔失敗只會留下沒人用的檔案，
     * 不應該讓使用者的操作跟著失敗。
     */
    default void deleteQuietly(String key) {
        try {
            delete(key);
        } catch (StorageException e) {
            System.err.println("刪除檔案失敗（留下沒人用的檔案，不影響紀錄）：" + key + "，" + e.getMessage());
        }
    }
}
