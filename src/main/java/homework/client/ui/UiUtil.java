package homework.client.ui;

import homework.common.exception.SubmissionException;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dialog;
import java.awt.FileDialog;
import java.awt.Frame;
import java.awt.Window;
import java.io.File;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/** 畫面共用的小工具 */
public final class UiUtil {
    private UiUtil() { }

    /** 背景要執行的工作（可能丟出業務例外） */
    public interface Task<T> {
        T run() throws SubmissionException;
    }

    /**
     * 在背景執行緒呼叫後端，完成後回到畫面執行緒更新畫面。
     * 這樣上傳大檔案時視窗不會卡住；發生錯誤會自動跳出錯誤訊息。
     */
    public static <T> void runAsync(Component parent, Task<T> task, Consumer<T> onSuccess) {
        runAsync(parent, task, onSuccess, null, null);
    }

    /** 同上，onFinally 不論成功或失敗都會執行（例如把按鈕恢復可按） */
    public static <T> void runAsync(Component parent, Task<T> task, Consumer<T> onSuccess, Runnable onFinally) {
        runAsync(parent, task, onSuccess, onFinally, null);
    }

    /**
     * 完整版：onError 不是 null 時，錯誤訊息交給它處理（例如顯示在表單下方），
     * 而不是跳出對話框。
     */
    public static <T> void runAsync(Component parent, Task<T> task, Consumer<T> onSuccess,
                                    Runnable onFinally, Consumer<String> onError) {
        if (parent != null) parent.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return task.run();
            }

            @Override
            protected void done() {
                if (parent != null) parent.setCursor(Cursor.getDefaultCursor());
                if (onFinally != null) onFinally.run();
                try {
                    onSuccess.accept(get());
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    String msg = cause instanceof SubmissionException
                            ? cause.getMessage() : "發生錯誤：" + cause;
                    if (onError != null) onError.accept(msg);
                    else showError(parent, msg);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }

    // ---------- 安全：關閉 HTML ----------

    /**
     * Swing 的「XSS」：JLabel、按鈕、表格儲存格的文字如果以 &lt;html&gt; 開頭，
     * Swing 會把它當成網頁來顯示，甚至會去下載 &lt;img src="http://..."&gt; 裡的圖片。
     * 姓名、作業標題、檔名都是別人輸入的，所以顯示這些文字的元件一律關閉 HTML。
     */
    public static <C extends JComponent> C safe(C c) {
        c.putClientProperty("html.disable", Boolean.TRUE);
        return c;
    }

    // ---------- 對話框 ----------

    public static void showError(Component parent, String message) {
        JOptionPane.showMessageDialog(parent, messageBody(message), "錯誤", JOptionPane.ERROR_MESSAGE);
    }

    public static void showInfo(Component parent, String message) {
        JOptionPane.showMessageDialog(parent, messageBody(message), "訊息", JOptionPane.INFORMATION_MESSAGE);
    }

    public static boolean confirm(Component parent, String message) {
        return JOptionPane.showConfirmDialog(parent, messageBody(message), "確認", JOptionPane.YES_NO_OPTION)
                == JOptionPane.YES_OPTION;
    }

    /**
     * 跳出一個輸入框讓使用者輸入一行文字（例如課程名稱、課程代碼）。
     * @return 輸入的文字（已去掉前後空白）；按「取消」或沒輸入回傳 null
     */
    public static String askText(Component parent, String title, String message, String initial) {
        javax.swing.JTextField field = new javax.swing.JTextField(initial == null ? "" : initial, 24);
        JPanel panel = new JPanel(new java.awt.BorderLayout(0, 8));
        panel.add(messageBody(message), java.awt.BorderLayout.NORTH);
        panel.add(field, java.awt.BorderLayout.CENTER);
        // 對話框出現後，讓游標直接停在輸入框
        field.addAncestorListener(new javax.swing.event.AncestorListener() {
            @Override public void ancestorAdded(javax.swing.event.AncestorEvent e) { field.requestFocusInWindow(); }
            @Override public void ancestorRemoved(javax.swing.event.AncestorEvent e) { }
            @Override public void ancestorMoved(javax.swing.event.AncestorEvent e) { }
        });
        int r = JOptionPane.showConfirmDialog(parent, panel, title,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (r != JOptionPane.OK_OPTION) return null;
        String v = field.getText().trim();
        return v.isEmpty() ? null : v;
    }

    /** 下拉選單裡的文字也是別人輸入的（例如課程名稱），一樣關閉 HTML */
    public static <E> javax.swing.JComboBox<E> safeCombo(javax.swing.JComboBox<E> combo) {
        java.awt.Component r = combo.getRenderer().getListCellRendererComponent(
                new javax.swing.JList<>(), null, -1, false, false);
        if (r instanceof JComponent) safe((JComponent) r);
        return combo;
    }

    /** 對話框內容用不能編輯的 JTextArea 顯示：支援換行，也不會解析 HTML */
    private static JComponent messageBody(String message) {
        JTextArea area = new JTextArea(message == null ? "" : message);
        area.setEditable(false);
        area.setOpaque(false);
        area.setFocusable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(Theme.font(Font.PLAIN, 14));
        area.setBorder(null);
        int width = Math.min(420, Math.max(220, area.getPreferredSize().width));
        area.setSize(new Dimension(width, Short.MAX_VALUE));
        area.setPreferredSize(new Dimension(width, area.getPreferredSize().height));
        return area;
    }

    // ---------- 表格 ----------

    /** 建立不能直接編輯儲存格的表格模型 */
    public static DefaultTableModel readOnlyModel(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
    }

    public static JTable singleSelectTable(DefaultTableModel model) {
        JTable table = new JTable(model);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getTableHeader().setReorderingAllowed(false);
        table.setFillsViewportHeight(true);
        table.setBackground(Theme.SURFACE);
        table.setDefaultRenderer(Object.class, new PaddedRenderer());
        safe(table.getTableHeader());
        return table;
    }

    /** 把表格放進沒有外框的捲動區（外框由外面的卡片負責） */
    public static JScrollPane scroll(Component c) {
        JScrollPane sp = new JScrollPane(c);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.getViewport().setBackground(Theme.SURFACE);
        return sp;
    }

    /** 指定某一欄用「彩色標籤」顯示狀態 */
    public static void useStatusPill(JTable table, int column) {
        table.getColumnModel().getColumn(column).setCellRenderer(new StatusPillRenderer());
    }

    /** 一般儲存格：左右留白、關閉 HTML */
    private static class PaddedRenderer extends DefaultTableCellRenderer {
        PaddedRenderer() {
            safe(this);
        }

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focus, int r, int c) {
            super.getTableCellRendererComponent(t, v, sel, false, r, c);
            setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
            return this;
        }
    }

    /** 依文字內容決定顏色的圓角狀態標籤（準時＝綠、遲交＝橘、未繳交＝灰、已截止＝紅…） */
    private static class StatusPillRenderer extends DefaultTableCellRenderer {
        private Color fg = Theme.MUTED;
        private Color bg = Theme.NEUTRAL_BG;
        private Color rowBg = Theme.SURFACE;

        StatusPillRenderer() {
            safe(this);
            setHorizontalAlignment(SwingConstants.LEFT);
        }

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focus, int r, int c) {
            super.getTableCellRendererComponent(t, v, sel, false, r, c);
            String text = v == null ? "" : v.toString();
            Color[] colors = statusColors(text);
            fg = colors[0];
            bg = colors[1];
            rowBg = sel ? t.getSelectionBackground() : t.getBackground();
            setForeground(fg);
            setFont(getFont().deriveFont(Font.BOLD, 12.5f));
            setBorder(BorderFactory.createEmptyBorder(0, 22, 0, 12));
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(rowBg);
            g2.fillRect(0, 0, getWidth(), getHeight());
            int textW = getFontMetrics(getFont()).stringWidth(getText());
            int h = 24;
            int y = (getHeight() - h) / 2;
            if (!getText().isEmpty()) {
                g2.setColor(bg);
                g2.fillRoundRect(12, y, textW + 20, h, h, h);
            }
            g2.dispose();
            setOpaque(false);
            super.paintComponent(g);
        }
    }

    /** 狀態文字 → {文字顏色, 背景顏色} */
    public static Color[] statusColors(String text) {
        if (text.startsWith("準時") || text.startsWith("開放")) return new Color[]{Theme.SUCCESS, Theme.SUCCESS_BG};
        if (text.startsWith("遲交") || text.contains("可遲交")) return new Color[]{Theme.WARNING, Theme.WARNING_BG};
        if (text.startsWith("已截止")) return new Color[]{Theme.DANGER, Theme.DANGER_BG};
        if (text.startsWith("未繳交")) return new Color[]{Theme.MUTED, Theme.NEUTRAL_BG};
        return new Color[]{Theme.INFO, Theme.INFO_BG};
    }

    /** 小型彩色標籤（例如「學生」「教師」身分） */
    public static JLabel badge(String text, Color fg, Color bg) {
        JLabel l = new JLabel(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(getBackground());
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
                g2.dispose();
                super.paintComponent(g);
            }
        };
        safe(l);
        l.setOpaque(false);
        l.setBackground(bg);
        l.setForeground(fg);
        l.setFont(Theme.font(Font.BOLD, 12));
        l.setBorder(BorderFactory.createEmptyBorder(3, 10, 3, 10));
        return l;
    }

    // ---------- 選檔案（Windows 原生檔案總管視窗） ----------

    /**
     * 為什麼不用 JFileChooser？Swing 自己畫的 JFileChooser 在 Windows 上要一個一個讀取
     * 資料夾裡檔案的圖示、捷徑、網路磁碟機，這些工作都在畫面執行緒上做，
     * 遇到檔案很多的資料夾（例如「下載」）、OneDrive 或連不到的網路磁碟機時，整個程式就會卡住。
     * java.awt.FileDialog 直接叫出 Windows 內建的檔案總管對話框，不會卡，
     * 而且長得跟其他 Windows 程式一樣（有快速存取、搜尋、預覽）。
     *
     * @return 使用者選的檔案；按「取消」回傳 null
     */
    public static File chooseOpenFile(Component parent, String title) {
        return showFileDialog(parent, title, FileDialog.LOAD, null);
    }

    /** 選擇「另存新檔」的位置，defaultName 是預設檔名；檔案已存在時 Windows 會自己問要不要覆蓋 */
    public static File chooseSaveFile(Component parent, String title, String defaultName) {
        return showFileDialog(parent, title, FileDialog.SAVE, defaultName);
    }

    private static File showFileDialog(Component parent, String title, int mode, String defaultName) {
        Window owner = parent == null ? null : SwingUtilities.getWindowAncestor(parent);
        if (parent instanceof Window) owner = (Window) parent;
        FileDialog dialog = owner instanceof Dialog ? new FileDialog((Dialog) owner, title, mode)
                : new FileDialog((Frame) owner, title, mode);
        if (lastDirectory != null) dialog.setDirectory(lastDirectory);
        if (defaultName != null) dialog.setFile(safeFileName(defaultName));
        dialog.setVisible(true); // 會停在這裡，直到使用者按下開啟／儲存／取消
        String file = dialog.getFile();
        String dir = dialog.getDirectory();
        dialog.dispose();
        if (file == null || dir == null) return null;
        lastDirectory = dir; // 下次打開時停在同一個資料夾
        return new File(dir, file);
    }

    /** 上次選檔案的資料夾 */
    private static String lastDirectory;

    /** 把 Windows 檔名不允許的字元換成底線，避免預設檔名讓對話框出錯 */
    private static String safeFileName(String name) {
        return name.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    public static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.2f MB", bytes / 1024.0 / 1024.0);
    }
}
