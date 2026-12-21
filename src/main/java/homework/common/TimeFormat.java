package homework.common;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** 統一的時間顯示／存檔格式 */
public final class TimeFormat {
    public static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    public static final DateTimeFormatter SECOND = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private TimeFormat() { }

    public static String minute(LocalDateTime t) {
        return t == null ? "" : t.format(MINUTE);
    }

    public static String second(LocalDateTime t) {
        return t == null ? "" : t.format(SECOND);
    }
}
