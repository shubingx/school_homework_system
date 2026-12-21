package homework.client.ui;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.text.JTextComponent;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;

/**
 * 表單的一個欄位：上方標籤、中間輸入框、下方提示／錯誤文字。
 * 錯誤時輸入框外框變紅（FlatLaf 的 JComponent.outline 屬性）。
 */
public class FormField extends JPanel {
    private final JComponent input;
    private final JLabel hint;
    private final String defaultHint;

    public FormField(String label, JComponent input, String placeholder, String hintText) {
        this.input = input;
        this.defaultHint = hintText == null ? " " : hintText;
        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));

        JLabel title = Theme.label(label, Font.BOLD, 13, Theme.TEXT);
        title.setAlignmentX(LEFT_ALIGNMENT);
        title.setBorder(BorderFactory.createEmptyBorder(0, 2, 6, 0));

        input.setAlignmentX(LEFT_ALIGNMENT);
        input.putClientProperty("JTextField.placeholderText", placeholder);
        input.putClientProperty("FlatLaf.style", "margin: 8,12,8,12");
        input.setFont(Theme.font(Font.PLAIN, 14));
        input.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        input.setPreferredSize(new Dimension(320, 42));

        hint = Theme.label(defaultHint, Font.PLAIN, 12, Theme.MUTED);
        hint.setAlignmentX(LEFT_ALIGNMENT);
        hint.setBorder(BorderFactory.createEmptyBorder(4, 2, 0, 0));

        add(title);
        add(input);
        add(hint);
        setAlignmentX(LEFT_ALIGNMENT);
        setMaximumSize(new Dimension(Integer.MAX_VALUE, getPreferredSize().height));
    }

    /** 顯示錯誤（紅框＋紅字），傳 null 代表清除錯誤 */
    public void setError(String message) {
        if (message == null) {
            input.putClientProperty("JComponent.outline", null);
            setHint(defaultHint, Theme.MUTED);
        } else {
            input.putClientProperty("JComponent.outline", "error");
            setHint(message, Theme.DANGER);
        }
    }

    public void setHint(String text, Color color) {
        hint.setText(text == null || text.isEmpty() ? " " : text);
        hint.setForeground(color);
    }

    public String text() {
        return input instanceof JTextComponent ? ((JTextComponent) input).getText() : "";
    }

    public JComponent input() {
        return input;
    }
}
