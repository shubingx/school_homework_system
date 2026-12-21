package homework.common;

/**
 * 帳號、姓名、密碼的規則。前端（即時提示）和後端（真正把關）共用同一份，
 * 但「後端一定要再檢查一次」：前端程式可以被改掉，只有後端的檢查才算數。
 */
public final class AccountRules {
    public static final int ID_MIN = 3;
    public static final int ID_MAX = 20;
    public static final int NAME_MAX = 20;
    public static final int PASSWORD_MIN = 8;
    public static final int PASSWORD_MAX = 64;

    private AccountRules() { }

    /** 帳號只允許英文字母和數字（白名單），回傳 null 代表沒問題，否則回傳錯誤訊息 */
    public static String checkId(String id) {
        if (id == null || id.trim().isEmpty()) return "請輸入帳號";
        String v = id.trim();
        if (v.length() < ID_MIN || v.length() > ID_MAX) {
            return "帳號長度需為 " + ID_MIN + "～" + ID_MAX + " 個字元";
        }
        if (!v.matches("[A-Za-z0-9]+")) return "帳號只能使用英文字母和數字";
        return null;
    }

    /** 姓名：不可有控制字元與 < > 等符號，也不能以 = + - @ 開頭（避免被 Excel 當成公式） */
    public static String checkName(String name) {
        if (name == null || name.trim().isEmpty()) return "請輸入姓名";
        String v = name.trim();
        if (v.codePointCount(0, v.length()) > NAME_MAX) return "姓名最多 " + NAME_MAX + " 個字";
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (Character.isISOControl(c) || "<>\"'&\\`".indexOf(c) >= 0) {
                return "姓名不能包含 < > & 等符號";
            }
        }
        if ("=+-@".indexOf(v.charAt(0)) >= 0) return "姓名不能以 = + - @ 開頭";
        return null;
    }

    /** 密碼：8～64 個字元，至少要有一個英文字母和一個數字，而且不能跟帳號一樣 */
    public static String checkPassword(String password, String id) {
        if (password == null || password.isEmpty()) return "請輸入密碼";
        if (password.length() < PASSWORD_MIN) return "密碼至少要 " + PASSWORD_MIN + " 個字元";
        if (password.length() > PASSWORD_MAX) return "密碼最多 " + PASSWORD_MAX + " 個字元";
        boolean letter = false;
        boolean digit = false;
        for (char c : password.toCharArray()) {
            if (Character.isISOControl(c)) return "密碼不能包含控制字元";
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) letter = true;
            if (c >= '0' && c <= '9') digit = true;
        }
        if (!letter || !digit) return "密碼需要同時包含英文字母和數字";
        if (id != null && password.equalsIgnoreCase(id.trim())) return "密碼不能和帳號相同";
        return null;
    }

    /** 把帳號整理成統一格式：去掉前後空白、轉大寫（帳號不分大小寫） */
    public static String normalizeId(String id) {
        return id == null ? "" : id.trim().toUpperCase(java.util.Locale.ROOT);
    }
}
