package homework.server;

/**
 * 後端設定，全部從環境變數讀取（部署到 EC2 時寫在 User Data / systemd 裡）：
 *   PORT          監聽的連接埠，預設 8080
 *   DATA_DIR      CSV 與本機檔案的資料夾，預設 ./data（多台 EC2 時指向 EFS，例如 /mnt/efs/data）
 *   STORAGE       s3（預設，正式環境）或 local（沒有 AWS 時在自己電腦開發、測試用）
 *   S3_BUCKET     存放作業檔案的 S3 bucket 名稱（STORAGE=s3 時必填）
 *   AWS_REGION    S3 所在區域，預設 us-east-1
 *   APP_TIMEZONE  判斷截止時間用的時區，預設 Asia/Taipei（EC2 預設是 UTC，不設定會差 8 小時）
 *   TOKEN_SECRET  簽章用的密鑰；多台 EC2 必須設定成同一個值，否則換機器就會被登出（建議 32 個字元以上）
 *   TEACHER_CODE  教師註冊碼：註冊時填對這組碼才會建立教師帳號；不設定就只能註冊學生
 *   TRUST_PROXY   true / false，放在 AWS ALB 後面時設 true，才會用 X-Forwarded-For 判斷使用者 IP
 */
public class ServerConfig {
    public int port = 8080;
    public String dataDir = "data";
    public String storage = "s3";
    public String s3Bucket;
    public String awsRegion = "us-east-1";
    public String tokenSecret;
    public String timeZone = "Asia/Taipei";
    public String teacherCode;
    public boolean trustProxy = false;

    public static ServerConfig fromEnv() {
        ServerConfig c = new ServerConfig();
        c.port = Integer.parseInt(env("PORT", "8080"));
        c.dataDir = env("DATA_DIR", "data");
        c.storage = env("STORAGE", "s3");
        c.s3Bucket = env("S3_BUCKET", null);
        c.awsRegion = env("AWS_REGION", "us-east-1");
        c.tokenSecret = env("TOKEN_SECRET", null);
        c.timeZone = env("APP_TIMEZONE", "Asia/Taipei");
        c.teacherCode = env("TEACHER_CODE", null);
        c.trustProxy = Boolean.parseBoolean(env("TRUST_PROXY", "false"));
        return c;
    }

    private static String env(String name, String def) {
        String v = System.getenv(name);
        return (v == null || v.isEmpty()) ? def : v;
    }
}
