package homework.server.service;

import homework.common.exception.TooManyAttemptsException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 防止暴力破解：記錄最近的失敗次數，太多次就暫時鎖住。
 *
 *   - 同一個帳號「從同一個 IP」5 分鐘內密碼錯 5 次 → 這個帳號在這個 IP 鎖 5 分鐘（擋「針對某人一直猜密碼」）
 *   - 同一個 IP 15 分鐘內登入失敗 100 次 → 這個 IP 鎖 15 分鐘（擋「換帳號一直猜」）
 *   - 同一個 IP 1 小時內最多註冊 60 個帳號（擋「大量灌假帳號」）
 *
 * 為什麼 IP 的上限不能太低？學校電腦教室、宿舍、校園 Wi-Fi 通常整棟樓共用同一個對外 IP，
 * 第一堂課全班一起註冊、一起登入時，上限太低會讓整間教室的學生都被鎖住。
 * 真正擋暴力破解的是「每個帳號 5 次」這一條。
 *
 * 為什麼帳號要跟 IP 一起算、而且只鎖 5 分鐘？如果只看帳號，任何人故意輸錯 5 次就能把同學的帳號
 * 鎖住（交作業前惡作劇），鎖住期間連正確密碼都進不去。改成「帳號＋IP」之後，別的網路的人鎖不到你；
 * 剩下的風險是同一間教室（同一個對外 IP）的人仍然鎖得到，所以鎖定時間縮短成 5 分鐘，減少影響。
 * 代價是：攻擊者換 IP 就能多猜幾次，但每個 IP 還有 100 次的上限，加上 PBKDF2 讓每次猜都很慢。
 *
 * 紀錄放在記憶體：重啟伺服器就會清空。多台 EC2 時每台各算各的，
 * 仍然能把猜密碼的速度壓低很多；若要更嚴格可以改存到共用的 Redis / DynamoDB。
 */
public class LoginThrottle {
    static final int MAX_FAILS_PER_ACCOUNT = 5;
    static final int MAX_FAILS_PER_IP = 100;
    static final int MAX_REGISTER_PER_IP = 60;
    /** 每位學生 15 分鐘內最多輸錯幾次課程代碼（防止一直亂猜別班的代碼） */
    static final int MAX_JOIN_FAILS = 10;
    static final Duration FAIL_WINDOW = Duration.ofMinutes(15);
    /** 帳號＋IP 的計次時間與鎖定時間 */
    static final Duration ACCOUNT_LOCK = Duration.ofMinutes(5);
    static final Duration REGISTER_WINDOW = Duration.ofHours(1);
    /** 每個 key 最多保留幾筆紀錄：要不小於上面最大的上限，否則永遠數不到上限 */
    private static final int KEEP_PER_KEY = Math.max(MAX_FAILS_PER_IP, MAX_REGISTER_PER_IP);
    /** 最多記錄幾個 key，避免攻擊者用大量假帳號把記憶體塞爆 */
    private static final int MAX_KEYS = 100_000;

    private final Clock clock;
    private final Map<String, Deque<Instant>> events = new HashMap<>();

    public LoginThrottle(Clock clock) {
        this.clock = clock;
    }

    /** 登入前呼叫：已經被鎖住就丟出例外 */
    public synchronized void checkLogin(String account, String ip) throws TooManyAttemptsException {
        check(accountKey(account, ip), MAX_FAILS_PER_ACCOUNT, ACCOUNT_LOCK, "這個帳號嘗試登入失敗太多次");
        check("ip:" + ip, MAX_FAILS_PER_IP, FAIL_WINDOW, "登入失敗太多次");
    }

    public synchronized void recordLoginFailure(String account, String ip) {
        add(accountKey(account, ip));
        add("ip:" + ip);
    }

    /** 登入成功：清掉這個帳號在這個 IP 的失敗紀錄（IP 的總數不清，免得攻擊者用自己的帳號洗掉紀錄） */
    public synchronized void recordLoginSuccess(String account, String ip) {
        events.remove(accountKey(account, ip));
    }

    private static String accountKey(String account, String ip) {
        return "acct:" + account + "@" + ip;
    }

    public synchronized void checkRegister(String ip) throws TooManyAttemptsException {
        check("reg:" + ip, MAX_REGISTER_PER_IP, REGISTER_WINDOW, "註冊太多帳號");
    }

    public synchronized void recordRegister(String ip) {
        add("reg:" + ip);
    }

    public synchronized void checkJoin(String studentId) throws TooManyAttemptsException {
        check("join:" + studentId, MAX_JOIN_FAILS, FAIL_WINDOW, "課程代碼輸錯太多次");
    }

    public synchronized void recordJoinFailure(String studentId) {
        add("join:" + studentId);
    }

    // ---------- 內部方法 ----------

    private void check(String key, int max, Duration window, String reason) throws TooManyAttemptsException {
        Deque<Instant> q = events.get(key);
        if (q == null) return;
        Instant now = clock.instant();
        prune(q, now, window);
        if (q.size() >= max) {
            // 最近 max 次失敗中最早的那一次，過了 window 才解鎖
            Instant[] arr = q.toArray(new Instant[0]);
            Instant unlock = arr[arr.length - max].plus(window);
            long minutes = Math.max(1, (Duration.between(now, unlock).getSeconds() + 59) / 60);
            throw new TooManyAttemptsException(reason + "，請 " + minutes + " 分鐘後再試");
        }
    }

    private void add(String key) {
        if (events.size() >= MAX_KEYS && !events.containsKey(key)) cleanup();
        Deque<Instant> q = events.computeIfAbsent(key, k -> new ArrayDeque<>());
        q.addLast(clock.instant());
        while (q.size() > KEEP_PER_KEY) q.removeFirst(); // 只需要保留最近幾筆
    }

    private static void prune(Deque<Instant> q, Instant now, Duration window) {
        while (!q.isEmpty() && q.peekFirst().plus(window).isBefore(now)) q.removeFirst();
    }

    /** 清掉已經過期的紀錄；如果還是太多就全部清空（寧可放行也不要讓伺服器記憶體不足） */
    private void cleanup() {
        Instant now = clock.instant();
        Iterator<Deque<Instant>> it = events.values().iterator();
        while (it.hasNext()) {
            Deque<Instant> q = it.next();
            prune(q, now, REGISTER_WINDOW);
            if (q.isEmpty()) it.remove();
        }
        if (events.size() >= MAX_KEYS) events.clear();
    }
}
