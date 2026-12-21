package homework.client.ui;

import homework.client.api.ApiClient;
import homework.common.AccountRules;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;

/** 修改密碼對話框：輸入舊密碼與兩次新密碼，改完後其他裝置的登入會失效 */
public class ChangePasswordDialog extends JDialog {
    private final ApiClient api;
    private final FormField oldPw = new FormField("目前的密碼", new JPasswordField(), "請輸入目前的密碼", null);
    private final FormField newPw = new FormField("新密碼", new JPasswordField(), "至少 8 個字元",
            "至少 8 個字元，需包含英文字母和數字");
    private final FormField newPw2 = new FormField("確認新密碼", new JPasswordField(), "再輸入一次新密碼", null);
    private final JButton ok = Theme.primaryButton("確認修改");

    public ChangePasswordDialog(JFrame owner, ApiClient api) {
        super(owner, "修改密碼", true);
        this.api = api;

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBackground(Theme.SURFACE);
        form.setBorder(BorderFactory.createEmptyBorder(24, 28, 8, 28));
        form.add(Theme.label("修改密碼", Font.BOLD, 20, Theme.TEXT));
        form.add(Box.createVerticalStrut(4));
        form.add(Theme.label("修改後，其他電腦上的登入會被自動登出", Font.PLAIN, 13, Theme.MUTED));
        form.add(Box.createVerticalStrut(18));
        form.add(oldPw);
        form.add(Box.createVerticalStrut(6));
        form.add(newPw);
        form.add(Box.createVerticalStrut(6));
        form.add(newPw2);

        JButton cancel = Theme.secondaryButton("取消");
        cancel.addActionListener(e -> dispose());
        ok.addActionListener(e -> submit());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setBackground(Theme.SURFACE);
        buttons.setBorder(BorderFactory.createEmptyBorder(8, 28, 22, 28));
        buttons.add(cancel);
        buttons.add(ok);

        getContentPane().setBackground(Theme.SURFACE);
        setLayout(new BorderLayout());
        add(form, BorderLayout.CENTER);
        add(buttons, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(ok);
        setSize(440, 470);
        setResizable(false);
        setLocationRelativeTo(owner);
    }

    private void submit() {
        String oldP = pw(oldPw);
        String newP = pw(newPw);
        String err = AccountRules.checkPassword(newP, api.getCurrentUser().getId());
        oldPw.setError(oldP.isEmpty() ? "請輸入目前的密碼" : null);
        newPw.setError(err);
        newPw2.setError(newP.equals(pw(newPw2)) ? null : "兩次輸入的新密碼不一樣");
        if (oldP.isEmpty() || err != null || !newP.equals(pw(newPw2))) return;

        ok.setEnabled(false);
        UiUtil.runAsync(this, () -> {
            api.changePassword(oldP, newP);
            return null;
        }, x -> {
            dispose();
            UiUtil.showInfo(getOwner(), "密碼已更新！");
        }, () -> ok.setEnabled(true), msg -> {
            if (msg.contains("目前的密碼")) oldPw.setError(msg);
            else newPw.setError(msg);
        });
    }

    private static String pw(FormField f) {
        return new String(((JPasswordField) f.input()).getPassword());
    }
}
