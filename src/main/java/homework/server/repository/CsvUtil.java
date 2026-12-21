package homework.server.repository;

import java.util.ArrayList;
import java.util.List;

/** 簡易 CSV 工具：處理欄位內含逗號、雙引號、換行的情況 */
public final class CsvUtil {
    private CsvUtil() { }

    /** 把多個欄位組成一行 CSV */
    public static String join(String... fields) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(escape(fields[i]));
        }
        return sb.toString();
    }

    public static String escape(String value) {
        if (value == null) return "";
        boolean needQuote = value.contains(",") || value.contains("\"")
                || value.contains("\n") || value.contains("\r");
        if (!needQuote) return value;
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    /**
     * 給「要用 Excel 開啟」的匯出檔用：防止 CSV 公式注入（CSV Injection）。
     * 如果儲存格以 = + - @ 或 Tab、換行開頭，Excel 會把它當成公式執行，
     * 例如檔名取成 =HYPERLINK("http://壞網站", "點我")。前面加一個單引號，Excel 就只會當成文字。
     * 注意：只用在匯出，系統自己的資料檔不需要（也不應該）加。
     */
    public static String joinForSpreadsheet(String... fields) {
        String[] safe = new String[fields.length];
        for (int i = 0; i < fields.length; i++) {
            String f = fields[i];
            if (f != null && !f.isEmpty() && "=+-@\t\r\n".indexOf(f.charAt(0)) >= 0) {
                f = "'" + f;
            }
            safe[i] = f;
        }
        return join(safe);
    }

    /**
     * 解析一筆 CSV 紀錄。因為欄位中可能含換行，
     * 傳入的 line 可能是讀到一半的紀錄，所以回傳 null 代表「引號還沒關，需要再讀下一行」。
     */
    public static List<String> parse(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cur.append(c);
                }
            } else if (c == '"') {
                inQuotes = true;
            } else if (c == ',') {
                fields.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        if (inQuotes) return null;
        fields.add(cur.toString());
        return fields;
    }
}
