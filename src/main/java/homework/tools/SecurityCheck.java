package homework.tools;

import homework.common.JsonUtil;
import homework.common.dto.AssignmentForm;
import homework.common.dto.ConfirmRequest;
import homework.common.dto.DownloadUrlResponse;
import homework.common.dto.UploadUrlRequest;
import homework.common.dto.UploadUrlResponse;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 權限（越權）測試（雲端課 G4）：故意送出「不該成功」的請求，確認全部被擋下來。
 * 跑完會印出一張表，可以直接截圖放進報告。
 *
 * 執行前要先用 SeedData 建好測試資料（會用到 LT0001、LT0002、作業 ALOAD、ALOADX）。
 *   java -cp campus-submit.jar homework.tools.SecurityCheck --server http://1.2.3.4:8080
 * 加上 --wait-expiry 會多等 11 分鐘，測試「預簽網址過期後不能再用」。
 */
public class SecurityCheck {
    private static final List<String[]> rows = new ArrayList<>();
    private static int passed;
    private static int failed;

    public static void main(String[] args) throws Exception {
        String server = RawHttp.arg(args, "server", "http://localhost:8080");
        String password = RawHttp.arg(args, "password", SeedData.DEFAULT_PASSWORD);
        boolean waitExpiry = RawHttp.flag(args, "wait-expiry");
        String a = SeedData.studentId(1);
        String b = SeedData.studentId(2);
        byte[] file = "security-check".getBytes();

        System.out.println("目標伺服器：" + server);
        RawHttp anon = new RawHttp(server);
        RawHttp alice = new RawHttp(server);
        RawHttp bob = new RawHttp(server);
        if (!alice.login(a, password).ok() || !bob.login(b, password).ok()) {
            System.out.println("測試帳號登入失敗，請先執行 SeedData 建立測試資料。");
            System.exit(1);
        }

        // ---------- 後端 API 的權限 ----------
        RawHttp.Resp r = anon.json("GET", "api/assignments", null);
        check("沒登入就呼叫 API", "403", r);

        RawHttp fake = new RawHttp(server);
        fake.setToken(alice.getToken().substring(0, alice.getToken().length() - 4) + "AAAA");
        r = fake.json("GET", "api/assignments", null);
        check("竄改登入憑證（token 簽章不對）", "403", r);

        AssignmentForm form = new AssignmentForm();
        form.title = "學生偷建作業";
        form.courseId = SeedData.COURSE;
        form.description = "x";
        form.dueTime = LocalDateTime.now().plusDays(1);
        form.maxSizeMb = 5;
        r = alice.json("POST", "api/assignments", form);
        check("學生呼叫老師才能用的「建立作業」", "403", r);

        r = alice.json("POST", "api/submissions/upload-url", uploadReq(SeedData.ASSIGNMENT_X, file.length));
        check("學生繳交「沒修的課」的作業", "403", r);

        r = alice.json("POST", "api/submissions/upload-url", uploadReq(SeedData.ASSIGNMENT, 21L * 1024 * 1024));
        check("申請上傳超過大小上限的檔案（21 MB > 20 MB）", "413", r);

        // 讓 B 先正常交一份，再讓 A 去下載 B 的檔案
        submit(bob, file);
        r = alice.json("GET", "api/submissions/" + SeedData.ASSIGNMENT + "/" + b + "/download", null);
        check("學生 A 下載學生 B 的作業", "403", r);

        // ---------- 預簽網址（上傳） ----------
        RawHttp.Resp ru = alice.json("POST", "api/submissions/upload-url", uploadReq(SeedData.ASSIGNMENT, file.length));
        if (!ru.ok()) {
            System.out.println("申請上傳網址失敗：" + ru.errorText());
            System.exit(1);
        }
        UploadUrlResponse up = JsonUtil.fromJson(ru.body, UploadUrlResponse.class);
        boolean s3 = up.uploadUrl.startsWith("https://") && up.uploadUrl.contains("amazonaws.com");
        System.out.println("儲存模式：" + (s3 ? "S3（預簽網址）" : "本機（伺服器簽章網址）"));

        r = alice.put(up.uploadUrl, "security-check-but-longer".getBytes());
        check("用預簽網址上傳「大小不同」的檔案", "4xx", r);

        if (s3) {
            String otherKey = up.uploadUrl.replace("/" + a + "/", "/" + b + "/");
            r = alice.put(otherKey, file);
            check("把預簽網址改成別人的路徑（冒名上傳）", "403", r);

            String noSig = up.uploadUrl.substring(0, up.uploadUrl.indexOf('?'));
            r = alice.put(noSig, file);
            check("不帶簽章直接上傳到 S3 bucket", "403", r);
        } else {
            skip("把預簽網址改成別人的路徑（冒名上傳）", "本機模式的網址不含路徑，S3 模式才測");
            skip("不帶簽章直接上傳到 S3 bucket", "S3 模式才測");
        }

        r = alice.put(up.uploadUrl, file);
        check("（對照組）用預簽網址正常上傳", "200", r);

        String t = up.ticket;
        String tampered = t.substring(0, t.length() - 4) + (t.endsWith("AAAA") ? "BBBB" : "AAAA");
        r = alice.json("POST", "api/submissions/confirm", new ConfirmRequest(tampered));
        check("竄改上傳憑證（ticket）後確認", "403", r);

        r = bob.json("POST", "api/submissions/confirm", new ConfirmRequest(up.ticket));
        check("學生 B 拿學生 A 的上傳憑證去確認", "403", r);

        r = alice.json("POST", "api/submissions/confirm", new ConfirmRequest(up.ticket));
        check("（對照組）學生 A 用自己的憑證確認", "200", r);

        // ---------- 下載 ----------
        RawHttp.Resp rd = alice.json("GET", "api/submissions/" + SeedData.ASSIGNMENT + "/" + a + "/download", null);
        if (rd.ok() && s3) {
            DownloadUrlResponse dl = JsonUtil.fromJson(rd.body, DownloadUrlResponse.class);
            String noSig = dl.downloadUrl.substring(0, dl.downloadUrl.indexOf('?'));
            r = anon.get(noSig);
            check("不帶簽章直接讀取 S3 上的作業檔案", "403", r);
            r = anon.get(dl.downloadUrl);
            check("（對照組）用預簽網址下載自己的檔案", "200", r);
        } else {
            skip("不帶簽章直接讀取 S3 上的作業檔案", "S3 模式才測");
        }

        // ---------- 過期 ----------
        if (waitExpiry) {
            RawHttp.Resp re = alice.json("POST", "api/submissions/upload-url", uploadReq(SeedData.ASSIGNMENT, file.length));
            UploadUrlResponse old = JsonUtil.fromJson(re.body, UploadUrlResponse.class);
            System.out.println("等待 11 分鐘讓預簽網址過期（網址有效期限 10 分鐘）...");
            Thread.sleep(11 * 60 * 1000L);
            r = alice.put(old.uploadUrl, file);
            check("使用過期的預簽網址上傳", "403", r);
        } else {
            skip("使用過期的預簽網址上傳", "加 --wait-expiry 才測（要等 11 分鐘）");
        }

        // ---------- 結果表 ----------
        System.out.println();
        System.out.println("==================== 權限測試結果 ====================");
        for (String[] row : rows) {
            if (row[0].equals("[--]")) {
                System.out.printf("%-4s %s%n       略過：%s%n", row[0], row[1], row[3]);
            } else {
                System.out.printf("%-4s %s%n       預期 %s，實際 %s%n", row[0], row[1], row[2], row[3]);
            }
        }
        System.out.println("======================================================");
        System.out.printf("通過 %d 項、未通過 %d 項%n", passed, failed);
        if (failed > 0) System.exit(2);
    }

    private static UploadUrlRequest uploadReq(String assignmentId, long size) {
        UploadUrlRequest req = new UploadUrlRequest();
        req.assignmentId = assignmentId;
        req.fileName = "homework.zip";
        req.fileSize = size;
        return req;
    }

    private static void submit(RawHttp api, byte[] file) throws Exception {
        RawHttp.Resp r = api.json("POST", "api/submissions/upload-url", uploadReq(SeedData.ASSIGNMENT, file.length));
        UploadUrlResponse up = JsonUtil.fromJson(r.body, UploadUrlResponse.class);
        api.put(up.uploadUrl, file);
        api.json("POST", "api/submissions/confirm", new ConfirmRequest(up.ticket));
    }

    /** expected：「200」「403」「413」或「4xx」（任何 400～499） */
    private static void check(String name, String expected, RawHttp.Resp r) {
        boolean ok = expected.equals("4xx") ? (r.status >= 400 && r.status < 500)
                : expected.equals(String.valueOf(r.status));
        String actual = r.status + (r.ok() ? "" : "（" + r.errorText() + "）");
        rows.add(new String[]{ok ? "[OK]" : "[X]", name, expected, actual});
        if (ok) passed++; else failed++;
        System.out.println((ok ? "[OK] " : "[X]  ") + name + " → " + actual);
    }

    private static void skip(String name, String why) {
        rows.add(new String[]{"[--]", name, "略過", why});
        System.out.println("[--] " + name + "（略過：" + why + "）");
    }
}
