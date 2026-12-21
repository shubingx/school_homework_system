package homework.client.ui;

import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.UIManager;
import java.awt.Color;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 整個前端的「設計規範」：顏色、字型、按鈕樣式都集中在這裡，
 * 想換主題色只要改這個檔案。外觀使用 FlatLaf（開源的現代化 Swing 外觀）。
 */
public final class Theme {
    // ---------- 顏色 ----------
    public static final Color PRIMARY = new Color(0x4F46E5);       // 主色：靛藍
    public static final Color PRIMARY_DARK = new Color(0x3730A3);
    public static final Color ACCENT = new Color(0x7C3AED);        // 漸層用的紫色
    public static final Color BACKGROUND = new Color(0xF4F6FB);    // 視窗底色
    public static final Color SURFACE = Color.WHITE;               // 卡片底色
    public static final Color BORDER = new Color(0xE5E7EB);
    public static final Color TEXT = new Color(0x111827);
    public static final Color MUTED = new Color(0x6B7280);
    public static final Color SUCCESS = new Color(0x15803D);
    public static final Color SUCCESS_BG = new Color(0xDCFCE7);
    public static final Color WARNING = new Color(0xB45309);
    public static final Color WARNING_BG = new Color(0xFEF3C7);
    public static final Color DANGER = new Color(0xDC2626);
    public static final Color DANGER_BG = new Color(0xFEE2E2);
    public static final Color INFO = new Color(0x1D4ED8);
    public static final Color INFO_BG = new Color(0xDBEAFE);
    public static final Color NEUTRAL_BG = new Color(0xF3F4F6);

    private static String fontFamily = Font.DIALOG;

    private Theme() { }

    /** 程式一啟動就呼叫：套用 FlatLaf 與全域樣式 */
    public static void install() {
        Map<String, String> extra = new HashMap<>();
        extra.put("@accentColor", "#4F46E5");
        FlatLaf.setGlobalExtraDefaults(extra);
        FlatLightLaf.setup();

        fontFamily = pickFont();
        UIManager.put("defaultFont", new Font(fontFamily, Font.PLAIN, 14));
        UIManager.put("Button.arc", 10);
        UIManager.put("Button.margin", new java.awt.Insets(6, 16, 6, 16));
        UIManager.put("TextField.margin", new java.awt.Insets(6, 10, 6, 10));
        UIManager.put("PasswordField.margin", new java.awt.Insets(6, 10, 6, 10));
        UIManager.put("Component.arc", 10);
        UIManager.put("TextComponent.arc", 10);
        UIManager.put("CheckBox.arc", 6);
        UIManager.put("Component.focusWidth", 2);
        UIManager.put("Component.innerFocusWidth", 0);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.thumbInsets", new java.awt.Insets(2, 2, 2, 2));
        UIManager.put("ScrollBar.width", 10);
        UIManager.put("Table.rowHeight", 34);
        UIManager.put("Table.showHorizontalLines", true);
        UIManager.put("Table.showVerticalLines", false);
        UIManager.put("Table.intercellSpacing", new java.awt.Dimension(0, 1));
        UIManager.put("Table.gridColor", new Color(0xF0F1F4));
        UIManager.put("Table.selectionBackground", new Color(0xE0E7FF));
        UIManager.put("Table.selectionForeground", TEXT);
        UIManager.put("Table.selectionInactiveBackground", new Color(0xEEF2FF));
        UIManager.put("Table.selectionInactiveForeground", TEXT);
        UIManager.put("TableHeader.background", new Color(0xF9FAFB));
        UIManager.put("TableHeader.foreground", MUTED);
        UIManager.put("TableHeader.height", 36);
        UIManager.put("TableHeader.separatorColor", new Color(0xF9FAFB));
        UIManager.put("TableHeader.bottomSeparatorColor", BORDER);
        UIManager.put("TabbedPane.selectedBackground", SURFACE);
        UIManager.put("TabbedPane.underlineColor", PRIMARY);
        UIManager.put("TabbedPane.tabHeight", 40);
        UIManager.put("TabbedPane.showTabSeparators", false);
        UIManager.put("SplitPane.dividerSize", 10);
        UIManager.put("SplitPaneDivider.style", "plain");
        UIManager.put("OptionPane.buttonMinimumWidth", 80);
        UIManager.put("PasswordField.showRevealButton", true); // 密碼框右側的「顯示密碼」眼睛
        UIManager.put("PasswordField.showCapsLock", true);     // 大寫鎖定時顯示提示圖示
        UIManager.put("Panel.background", BACKGROUND);
    }

    /** Windows 上優先用微軟正黑體，其他系統找得到哪個中文字型就用哪個 */
    private static String pickFont() {
        List<String> wanted = Arrays.asList("Microsoft JhengHei UI", "Microsoft JhengHei",
                "PingFang TC", "Noto Sans CJK TC", "Noto Sans TC", "Noto Sans CJK JP");
        List<String> installed = Arrays.asList(
                GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
        for (String f : wanted) {
            if (installed.contains(f)) return f;
        }
        return Font.DIALOG;
    }

    public static Font font(int style, float size) {
        return new Font(fontFamily, style, Math.round(size));
    }

    // ---------- 常用元件樣式 ----------

    /** 主要按鈕（實心主色），一個畫面通常只放一個 */
    public static JButton primaryButton(String text) {
        JButton b = new JButton(text);
        b.putClientProperty("FlatLaf.style",
                "background: #4F46E5; foreground: #FFFFFF; borderWidth: 0; focusedBorderColor: #A5B4FC;"
                        + "hoverBackground: #4338CA; pressedBackground: #3730A3; font: bold;"
                        // 被設成「按 Enter 觸發」的預設按鈕時，FlatLaf 用另一組 default.* 樣式
                        + "default.background: #4F46E5; default.foreground: #FFFFFF; default.borderWidth: 0;"
                        + "default.hoverBackground: #4338CA; default.pressedBackground: #3730A3;"
                        + "default.focusedBackground: #4F46E5; default.focusedBorderColor: #A5B4FC;");
        b.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        return b;
    }

    /** 一般按鈕（白底灰框） */
    public static JButton secondaryButton(String text) {
        JButton b = new JButton(text);
        b.putClientProperty("FlatLaf.style", "background: #FFFFFF; borderColor: #D1D5DB;");
        b.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        return b;
    }

    /** 危險操作按鈕（紅字），例如刪除、撤回 */
    public static JButton dangerButton(String text) {
        JButton b = new JButton(text);
        b.putClientProperty("FlatLaf.style",
                "background: #FFFFFF; foreground: #DC2626; borderColor: #FCA5A5; hoverBackground: #FEF2F2;");
        b.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        return b;
    }

    /** 看起來像超連結的按鈕 */
    public static JButton linkButton(String text) {
        JButton b = new JButton(text);
        b.putClientProperty("JButton.buttonType", "borderless");
        b.putClientProperty("FlatLaf.style", "foreground: #4F46E5; font: bold;");
        b.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        return b;
    }

    /** 安全的文字標籤：關閉 HTML 解析（見 UiUtil.safe 的說明） */
    public static JLabel label(String text, int style, float size, Color color) {
        JLabel l = UiUtil.safe(new JLabel(text));
        l.setFont(font(style, size));
        l.setForeground(color);
        return l;
    }
}
