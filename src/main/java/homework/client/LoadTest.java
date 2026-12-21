package homework.client;

import homework.common.JsonUtil;
import homework.common.dto.ConfirmRequest;
import homework.common.dto.UploadUrlRequest;
import homework.common.dto.UploadUrlResponse;
import homework.tools.RawHttp;
import homework.tools.SeedData;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 壓力測試工具（雲端課 E3）：模擬「截止前大量學生同時交作業」。
 *
 * 流程：
 *   1. 登入階段：N 個學生同時登入（分開計時，因為密碼雜湊很吃 CPU，會影響結果）
 *   2. 繳交階段：所有人登入完後「同時起跑」，每人繳交 rounds 次，每次分成三步計時：
 *        申請網址（後端） → 上傳檔案（S3 模式直傳 S3；本機模式經過後端） → 確認（後端）
 *   3. 印出成功率、平均／P50／P90／P95／P99／最大回應時間，並把一列結果附加到 CSV
 *
 * 執行前要先用 homework.tools.SeedData 建好測試帳號（LT0001…）與作業 ALOAD。
 *
 * 例：java -cp campus-submit.jar homework.client.LoadTest --server http://1.2.3.4:8080 --users 100 --size-kb 1024 --label s3
 *
 * 參數（都可省略）：
 *   --server     伺服器網址，預設 http://localhost:8080
 *   --users      同時繳交的學生人數，預設 50
 *   --rounds     每人繳交幾次，預設 1（模擬「每人交一次」最接近真實）
 *   --size-kb    檔案大小（KB），預設 1024（1 MB）
 *   --label      這次測試的名稱（例如 s3、local），會寫進結果 CSV，方便比較
 *   --out        結果 CSV 檔名，預設 loadtest-results.csv（每跑一次附加一列）
 *   --raw        另存每一筆請求明細的 CSV 檔名（畫圖用，可省略）
 *   --password   測試帳號密碼，預設 Load1234
 *   --assignment 作業編號，預設 ALOAD
 *   --login-concurrency 最多幾個人同時登入，預設等於 users（全部一起登入）。
 *                人數很多時（例如 500 人）登入會因為密碼雜湊排隊超過 60 秒而逾時，
 *                設成 50 可以分批登入；登入只是準備，繳交階段仍然是所有人同時起跑
 */
public class LoadTest {

    /** 一次繳交的計時結果 */
    static class Sample {
        String student;
        int round;
        boolean ok;
        long urlMs;
        long putMs;
        long confirmMs;
        long totalMs;
        String error = "";
    }

    public static void main(String[] args) throws Exception {
        String server = RawHttp.arg(args, "server", "http://localhost:8080");
        int users = Integer.parseInt(RawHttp.arg(args, "users", "50"));
        int rounds = Integer.parseInt(RawHttp.arg(args, "rounds", "1"));
        int sizeKb = Integer.parseInt(RawHttp.arg(args, "size-kb", "1024"));
        String label = RawHttp.arg(args, "label", "test");
        String out = RawHttp.arg(args, "out", "loadtest-results.csv");
        String raw = RawHttp.arg(args, "raw", null);
        String password = RawHttp.arg(args, "password", SeedData.DEFAULT_PASSWORD);
        String assignmentId = RawHttp.arg(args, "assignment", SeedData.ASSIGNMENT);
        int loginConcurrency = Integer.parseInt(RawHttp.arg(args, "login-concurrency", String.valueOf(users)));
        java.util.concurrent.Semaphore loginGate = new java.util.concurrent.Semaphore(Math.max(1, loginConcurrency));

        byte[] file = new byte[sizeKb * 1024];
        new Random(42).nextBytes(file); // 隨機內容，跟真實的壓縮檔一樣無法再壓縮

        System.out.printf("目標 %s｜%d 位學生同時繳交｜每人 %d 次｜檔案 %d KB｜標籤 %s%n",
                server, users, rounds, sizeKb, label);

        ExecutorService pool = Executors.newFixedThreadPool(users);
        RawHttp[] clients = new RawHttp[users];

        // ---------- 1. 登入階段 ----------
        System.out.println("[1/2] 登入中...");
        List<Long> loginMs = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger loginFail = new AtomicInteger();
        Map<String, Integer> loginErrors = new ConcurrentHashMap<>();
        long loginStart = System.nanoTime();
        List<Future<?>> fs = new ArrayList<>();
        for (int i = 0; i < users; i++) {
            final int idx = i;
            fs.add(pool.submit(() -> {
                String id = SeedData.studentId(idx + 1);
                RawHttp api = new RawHttp(server);
                try {
                    loginGate.acquire();
                    RawHttp.Resp r;
                    try {
                        r = api.login(id, password);
                    } finally {
                        loginGate.release();
                    }
                    if (r.ok()) {
                        clients[idx] = api;
                        loginMs.add(r.millis);
                    } else {
                        loginFail.incrementAndGet();
                        loginErrors.merge(r.errorText(), 1, Integer::sum);
                    }
                } catch (Exception e) {
                    loginFail.incrementAndGet();
                    loginErrors.merge(shortError(e), 1, Integer::sum);
                }
            }));
        }
        for (Future<?> f : fs) f.get();
        double loginSec = (System.nanoTime() - loginStart) / 1e9;
        Stats ls = new Stats(loginMs);
        System.out.printf("      登入成功 %d、失敗 %d，全部登入完花 %.1f 秒（平均 %d ms、P95 %d ms、最大 %d ms）%n",
                loginMs.size(), loginFail.get(), loginSec, ls.avg, ls.p(95), ls.max);
        printErrors(loginErrors);
        if (loginMs.isEmpty()) {
            System.out.println("沒有任何帳號登入成功，請確認：伺服器網址、是否已執行 SeedData、密碼是否正確。");
            pool.shutdownNow();
            System.exit(1);
        }

        // ---------- 2. 繳交階段：所有人同時起跑 ----------
        System.out.println("[2/2] 所有人同時繳交中...");
        List<Sample> samples = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch startGate = new CountDownLatch(1);
        fs.clear();
        for (int i = 0; i < users; i++) {
            RawHttp api = clients[i];
            if (api == null) continue;
            String id = SeedData.studentId(i + 1);
            fs.add(pool.submit(() -> {
                startGate.await();
                for (int r = 0; r < rounds; r++) {
                    samples.add(submitOnce(api, id, r + 1, assignmentId, file));
                }
                return null;
            }));
        }
        long submitStart = System.nanoTime();
        startGate.countDown();
        for (Future<?> f : fs) f.get();
        double submitSec = (System.nanoTime() - submitStart) / 1e9;
        pool.shutdown();

        // ---------- 3. 統計 ----------
        List<Long> total = new ArrayList<>();
        List<Long> urlT = new ArrayList<>();
        List<Long> putT = new ArrayList<>();
        List<Long> confT = new ArrayList<>();
        Map<String, Integer> errors = new TreeMap<>();
        int ok = 0;
        for (Sample s : samples) {
            if (s.ok) {
                ok++;
                total.add(s.totalMs);
                urlT.add(s.urlMs);
                putT.add(s.putMs);
                confT.add(s.confirmMs);
            } else {
                errors.merge(s.error, 1, Integer::sum);
            }
        }
        int attempts = samples.size();
        int fail = attempts - ok;
        double failRate = attempts == 0 ? 0 : fail * 100.0 / attempts;
        double tput = ok / submitSec;
        double mbps = ok * (double) sizeKb / 1024 / submitSec;
        Stats t = new Stats(total);
        Stats u = new Stats(urlT);
        Stats p = new Stats(putT);
        Stats c = new Stats(confT);

        System.out.println();
        System.out.println("================ 測試結果 ================");
        System.out.printf("繳交次數 %d｜成功 %d｜失敗 %d｜失敗率 %.1f%%%n", attempts, ok, fail, failRate);
        System.out.printf("全部完成花 %.1f 秒｜吞吐量 %.1f 次/秒（%.1f MB/秒）%n", submitSec, tput, mbps);
        System.out.println("回應時間（毫秒）          平均     P50     P90     P95     P99    最大");
        printRow("整次繳交", t);
        printRow("  1.申請網址(後端)", u);
        printRow("  2.上傳檔案", p);
        printRow("  3.確認(後端)", c);
        printErrors(errors);
        System.out.println("==========================================");

        appendSummary(Paths.get(out), label, server, users, rounds, sizeKb, attempts, ok, fail, failRate,
                submitSec, tput, mbps, t, u, p, c, ls, loginFail.get());
        System.out.println("已把這次結果附加到 " + Paths.get(out).toAbsolutePath());
        if (raw != null) {
            writeRaw(Paths.get(raw), samples);
            System.out.println("每筆請求明細已存到 " + Paths.get(raw).toAbsolutePath());
        }
    }

    /** 走一次完整繳交流程，三個步驟分別計時 */
    private static Sample submitOnce(RawHttp api, String studentId, int round, String assignmentId, byte[] file) {
        Sample s = new Sample();
        s.student = studentId;
        s.round = round;
        long t0 = System.nanoTime();
        try {
            UploadUrlRequest req = new UploadUrlRequest();
            req.assignmentId = assignmentId;
            req.fileName = "homework.zip";
            req.fileSize = file.length;
            RawHttp.Resp r1 = api.json("POST", "api/submissions/upload-url", req);
            s.urlMs = r1.millis;
            if (!r1.ok()) return fail(s, t0, "申請網址：" + r1.errorText());
            UploadUrlResponse url = JsonUtil.fromJson(r1.body, UploadUrlResponse.class);

            RawHttp.Resp r2 = api.put(url.uploadUrl, file);
            s.putMs = r2.millis;
            if (!r2.ok()) return fail(s, t0, "上傳：" + r2.errorText());

            RawHttp.Resp r3 = api.json("POST", "api/submissions/confirm", new ConfirmRequest(url.ticket));
            s.confirmMs = r3.millis;
            if (!r3.ok()) return fail(s, t0, "確認：" + r3.errorText());

            s.ok = true;
            s.totalMs = (System.nanoTime() - t0) / 1_000_000;
        } catch (Exception e) {
            fail(s, t0, shortError(e));
        }
        return s;
    }

    private static Sample fail(Sample s, long t0, String error) {
        s.ok = false;
        s.error = error;
        s.totalMs = (System.nanoTime() - t0) / 1_000_000;
        return s;
    }

    private static String shortError(Exception e) {
        if (e instanceof java.net.http.HttpTimeoutException) return "逾時（伺服器太久沒回應）";
        if (e instanceof java.net.ConnectException) return "連不上伺服器";
        String m = e.getMessage();
        return e.getClass().getSimpleName() + (m == null ? "" : "：" + (m.length() > 60 ? m.substring(0, 60) : m));
    }

    private static void printRow(String name, Stats s) {
        System.out.printf("%-20s %7d %7d %7d %7d %7d %7d%n", name, s.avg, s.p(50), s.p(90), s.p(95), s.p(99), s.max);
    }

    private static void printErrors(Map<String, Integer> errors) {
        if (errors.isEmpty()) return;
        System.out.println("失敗原因：");
        errors.entrySet().stream()
                .sorted((a, b) -> b.getValue() - a.getValue())
                .limit(8)
                .forEach(e -> System.out.println("  " + e.getValue() + " 次  " + e.getKey()));
    }

    private static void appendSummary(Path out, String label, String server, int users, int rounds, int sizeKb,
                                      int attempts, int ok, int fail, double failRate, double sec, double tput,
                                      double mbps, Stats t, Stats u, Stats p, Stats c, Stats login, int loginFail)
            throws IOException {
        boolean newFile = !Files.exists(out);
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(out, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND))) {
            if (newFile) {
                w.print('\uFEFF'); // BOM：讓 Excel 正確顯示中文
                w.println("time,label,server,users,rounds,size_kb,attempts,success,fail,fail_rate_pct,"
                        + "duration_s,throughput_per_s,throughput_mb_s,"
                        + "avg_ms,p50_ms,p90_ms,p95_ms,p99_ms,max_ms,"
                        + "url_avg_ms,url_p95_ms,put_avg_ms,put_p95_ms,confirm_avg_ms,confirm_p95_ms,"
                        + "login_avg_ms,login_p95_ms,login_fail");
            }
            String time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            w.printf("%s,%s,%s,%d,%d,%d,%d,%d,%d,%.1f,%.1f,%.1f,%.1f,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d%n",
                    time, label.replace(',', ' '), server, users, rounds, sizeKb, attempts, ok, fail, failRate,
                    sec, tput, mbps, t.avg, t.p(50), t.p(90), t.p(95), t.p(99), t.max,
                    u.avg, u.p(95), p.avg, p.p(95), c.avg, c.p(95), login.avg, login.p(95), loginFail);
        }
    }

    private static void writeRaw(Path raw, List<Sample> samples) throws IOException {
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(raw, StandardCharsets.UTF_8))) {
            w.print('\uFEFF');
            w.println("student,round,ok,total_ms,url_ms,put_ms,confirm_ms,error");
            for (Sample s : samples) {
                w.printf("%s,%d,%s,%d,%d,%d,%d,%s%n", s.student, s.round, s.ok, s.totalMs, s.urlMs, s.putMs,
                        s.confirmMs, s.error.replace(',', ' ').replace('\n', ' '));
            }
        }
    }

    /** 平均與百分位數（P95 = 95% 的請求都比這個快） */
    static class Stats {
        final List<Long> sorted;
        final long avg;
        final long max;

        Stats(List<Long> values) {
            sorted = new ArrayList<>(values);
            Collections.sort(sorted);
            long sum = 0;
            for (long v : sorted) sum += v;
            avg = sorted.isEmpty() ? 0 : sum / sorted.size();
            max = sorted.isEmpty() ? 0 : sorted.get(sorted.size() - 1);
        }

        long p(int pct) {
            if (sorted.isEmpty()) return 0;
            int idx = (int) Math.ceil(pct / 100.0 * sorted.size()) - 1;
            return sorted.get(Math.max(0, Math.min(idx, sorted.size() - 1)));
        }
    }
}
