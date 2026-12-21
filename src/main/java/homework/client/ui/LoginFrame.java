package homework.client.ui;

import homework.client.api.ApiClient;
import homework.common.AccountRules;
import homework.common.model.User;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.RenderingHints;
import java.util.Arrays;

/**
 * 登入／註冊畫面。左邊是品牌區，右邊用 CardLayout 切換「登入」與「註冊」兩張表單。
 * 錯誤訊息直接顯示在表單上（不跳視窗），輸入時即時檢查格式。
 */
public class LoginFrame extends JFrame {
    private static final String LOGIN = "login";
    private static final String REGISTER = "register";

    private final CardLayout cards = new CardLayout();
    private final JPanel cardPanel = new JPanel(cards);

    // 連線設定（兩張表單共用）
    private final JTextField serverField = new JTextField();
    private final JButton serverToggle = Theme.linkButton("");
    private final JPanel serverRow = new JPanel(new BorderLayout(8, 0));

    // 登入表單
    private final FormField loginId = new FormField("帳號", new JTextField(), "學號或教師編號", null);
    private final FormField loginPw = new FormField("密碼", new JPasswordField(), "請輸入密碼", null);
    private final JButton loginButton = Theme.primaryButton("登入");
    private final Banner loginBanner = new Banner();

    // 註冊表單
    private final FormField regId = new FormField("帳號", new JTextField(), "學號或教師編號", "英文字母或數字 3～20 字");
    private final FormField regName = new FormField("姓名", new JTextField(), null, null);
    private final FormField regPw = new FormField("密碼", new JPasswordField(), "至少 8 個字元",
            "至少 8 個字元，需包含英文字母和數字");
    private final FormField regPw2 = new FormField("確認密碼", new JPasswordField(), "再輸入一次密碼", null);
    private final JCheckBox teacherBox = new JCheckBox("我是教師（需要教師註冊碼）");
    private final FormField regCode = new FormField("教師註冊碼", new JPasswordField(), null, null);
    private final StrengthBar strength = new StrengthBar();
    private final JButton registerButton = Theme.primaryButton("建立帳號並登入");
    private final Banner registerBanner = new Banner();

    public LoginFrame(String defaultServer) {
        super("校園作業繳交系統");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        serverField.setText(defaultServer);

        JPanel right = new JPanel(new BorderLayout());
        right.setBackground(Theme.SURFACE);
        cardPanel.setOpaque(false);
        cardPanel.add(center(buildLoginForm()), LOGIN);
        cardPanel.add(center(buildRegisterForm()), REGISTER);
        right.add(cardPanel, BorderLayout.CENTER);
        right.add(buildServerSettings(), BorderLayout.SOUTH);

        setLayout(new BorderLayout());
        add(new BrandPanel(), BorderLayout.WEST);
        add(right, BorderLayout.CENTER);
        setSize(980, 680);
        setMinimumSize(new Dimension(900, 640));
        setLocationRelativeTo(null);
        showCard(LOGIN);
    }

    // ---------- 版面 ----------

    private JPanel buildLoginForm() {
        JPanel form = column();
        form.add(Theme.label("歡迎回來", Font.BOLD, 28, Theme.TEXT));
        form.add(Box.createVerticalStrut(6));
        form.add(Theme.label("請登入你的帳號", Font.PLAIN, 14, Theme.MUTED));
        form.add(Box.createVerticalStrut(24));
        form.add(loginBanner);
        form.add(loginId);
        form.add(Box.createVerticalStrut(8));
        form.add(loginPw);
        form.add(Box.createVerticalStrut(16));
        stretch(loginButton);
        form.add(loginButton);
        form.add(Box.createVerticalStrut(18));
        form.add(switchRow("還沒有帳號？", "立即註冊", () -> showCard(REGISTER)));

        loginButton.addActionListener(e -> doLogin());
        clearErrorOnType(loginId, loginBanner);
        clearErrorOnType(loginPw, loginBanner);
        return form;
    }

    private JPanel buildRegisterForm() {
        JPanel form = column();
        form.add(Theme.label("建立新帳號", Font.BOLD, 28, Theme.TEXT));
        form.add(Box.createVerticalStrut(22));
        form.add(registerBanner);

        JPanel twoCols = new JPanel(new java.awt.GridLayout(1, 2, 12, 0));
        twoCols.setOpaque(false);
        twoCols.setAlignmentX(LEFT_ALIGNMENT);
        twoCols.add(regId);
        twoCols.add(regName);
        twoCols.setMaximumSize(new Dimension(Integer.MAX_VALUE, twoCols.getPreferredSize().height));
        form.add(twoCols);
        form.add(Box.createVerticalStrut(4));
        form.add(regPw);
        form.add(strength);
        form.add(Box.createVerticalStrut(8));
        form.add(regPw2);
        form.add(Box.createVerticalStrut(4));
        teacherBox.setOpaque(false);
        teacherBox.setAlignmentX(LEFT_ALIGNMENT);
        teacherBox.setFont(Theme.font(Font.PLAIN, 13));
        form.add(teacherBox);
        form.add(Box.createVerticalStrut(6));
        regCode.setVisible(false);
        form.add(regCode);
        form.add(Box.createVerticalStrut(10));
        stretch(registerButton);
        form.add(registerButton);
        form.add(Box.createVerticalStrut(14));
        form.add(switchRow("已經有帳號了？", "返回登入", () -> showCard(LOGIN)));

        teacherBox.addActionListener(e -> {
            regCode.setVisible(teacherBox.isSelected());
            form.revalidate();
        });
        registerButton.addActionListener(e -> doRegister());
        for (FormField f : Arrays.asList(regId, regName, regPw, regPw2, regCode)) {
            clearErrorOnType(f, registerBanner);
        }
        onChange(regPw, () -> strength.update(pw(regPw)));
        return form;
    }

    private JComponent buildServerSettings() {
        JPanel south = new JPanel();
        south.setLayout(new BoxLayout(south, BoxLayout.Y_AXIS));
        south.setOpaque(false);
        south.setBorder(BorderFactory.createEmptyBorder(0, 24, 14, 24));

        serverField.putClientProperty("JTextField.placeholderText", "http://localhost:8080");
        serverField.putClientProperty("FlatLaf.style", "margin: 4,8,4,8");
        serverRow.setOpaque(false);
        serverRow.add(Theme.label("伺服器網址", Font.PLAIN, 12, Theme.MUTED), BorderLayout.WEST);
        serverRow.add(serverField, BorderLayout.CENTER);
        serverRow.setVisible(false);
        serverRow.setMaximumSize(new Dimension(420, 32));

        serverToggle.setFont(Theme.font(Font.PLAIN, 12));
        serverToggle.putClientProperty("FlatLaf.style", "foreground: #6B7280;");
        updateServerToggle();
        serverToggle.addActionListener(e -> {
            serverRow.setVisible(!serverRow.isVisible());
            updateServerToggle();
            south.revalidate();
        });

        JPanel toggleRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        toggleRow.setOpaque(false);
        toggleRow.add(serverToggle);
        JPanel fieldRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        fieldRow.setOpaque(false);
        serverRow.setPreferredSize(new Dimension(420, 32));
        fieldRow.add(serverRow);
        south.add(fieldRow);
        south.add(toggleRow);
        return south;
    }

    private void updateServerToggle() {
        String url = serverField.getText().trim();
        serverToggle.setText((serverRow.isVisible() ? "收起連線設定" : "連線設定：" + url));
    }

    // ---------- 動作 ----------

    private void showCard(String name) {
        cards.show(cardPanel, name);
        getRootPane().setDefaultButton(LOGIN.equals(name) ? loginButton : registerButton); // 按 Enter 送出
        (LOGIN.equals(name) ? loginId : regId).input().requestFocusInWindow();
    }

    private void doLogin() {
        loginBanner.hideMessage();
        String id = loginId.text().trim();
        String password = pw(loginPw);
        boolean ok = true;
        if (id.isEmpty()) {
            loginId.setError("請輸入帳號");
            ok = false;
        }
        if (password.isEmpty()) {
            loginPw.setError("請輸入密碼");
            ok = false;
        }
        if (!ok) return;

        ApiClient api = newApi();
        setBusy(loginButton, true, "登入中…");
        UiUtil.runAsync(this, () -> api.login(id, password), user -> openMain(api, user),
                () -> setBusy(loginButton, false, "登入"), msg -> {
                    ((JPasswordField) loginPw.input()).setText(""); // 先清密碼（會觸發清除錯誤），再顯示錯誤
                    loginBanner.showError(msg);
                    loginPw.input().requestFocusInWindow();
                });
    }

    private void doRegister() {
        registerBanner.hideMessage();
        String id = regId.text().trim();
        String name = regName.text().trim();
        String password = pw(regPw);
        String code = teacherBox.isSelected() ? pw(regCode) : null;

        // 前端先檢查一次，讓使用者馬上知道哪裡要改（後端還會再檢查一次）
        boolean ok = check(regId, AccountRules.checkId(id));
        ok &= check(regName, AccountRules.checkName(name));
        ok &= check(regPw, AccountRules.checkPassword(password, id));
        ok &= check(regPw2, password.equals(pw(regPw2)) ? null : "兩次輸入的密碼不一樣");
        if (teacherBox.isSelected()) ok &= check(regCode, code.isEmpty() ? "請輸入教師註冊碼" : null);
        if (!ok) return;

        ApiClient api = newApi();
        setBusy(registerButton, true, "建立中…");
        UiUtil.runAsync(this, () -> api.register(id, name, password, code), user -> {
            UiUtil.showInfo(this, "註冊成功！歡迎加入，" + user.getName() + "。");
            openMain(api, user);
        }, () -> setBusy(registerButton, false, "建立帳號並登入"), registerBanner::showError);
    }

    private ApiClient newApi() {
        ApiClient api = new ApiClient(serverField.getText());
        if (api.isInsecureRemote()) {
            System.out.println("[警告] 伺服器網址是 http://，密碼會以明文傳送，正式上線請改用 https://");
        }
        return api;
    }

    private void openMain(ApiClient api, User user) {
        dispose();
        user.displayMenu(new SwingMenuHost(api, serverField.getText().trim())); // 多型：學生／教師開不同畫面
    }

    // ---------- 小工具 ----------

    private static boolean check(FormField f, String error) {
        f.setError(error);
        return error == null;
    }

    private static String pw(FormField f) {
        return new String(((JPasswordField) f.input()).getPassword());
    }

    private static void setBusy(JButton b, boolean busy, String text) {
        b.setEnabled(!busy);
        b.setText(text);
    }

    private static void stretch(JComponent c) {
        c.setAlignmentX(LEFT_ALIGNMENT);
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        c.setPreferredSize(new Dimension(320, 44));
        c.setFont(Theme.font(Font.BOLD, 15));
    }

    private static JPanel column() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setPreferredSize(new Dimension(380, p.getPreferredSize().height));
        return p;
    }

    /** 把表單放在右半邊正中間，固定寬度 */
    private static JPanel center(JPanel form) {
        for (java.awt.Component c : form.getComponents()) {
            if (c instanceof JComponent) ((JComponent) c).setAlignmentX(LEFT_ALIGNMENT);
        }
        JPanel wrap = new JPanel(new GridBagLayout());
        wrap.setOpaque(false);
        form.setPreferredSize(null);
        JPanel fixed = new JPanel(new BorderLayout());
        fixed.setOpaque(false);
        fixed.add(form, BorderLayout.CENTER);
        fixed.setPreferredSize(new Dimension(380, form.getPreferredSize().height + 40));
        wrap.add(fixed);
        return wrap;
    }

    private static JComponent switchRow(String text, String link, Runnable action) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        row.setOpaque(false);
        row.setAlignmentX(LEFT_ALIGNMENT);
        row.add(Theme.label(text, Font.PLAIN, 13, Theme.MUTED));
        JButton b = Theme.linkButton(link);
        b.setFont(Theme.font(Font.BOLD, 13));
        b.addActionListener(e -> action.run());
        row.add(b);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    private static void onChange(FormField f, Runnable r) {
        if (!(f.input() instanceof javax.swing.text.JTextComponent)) return;
        ((javax.swing.text.JTextComponent) f.input()).getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { r.run(); }
            @Override public void removeUpdate(DocumentEvent e) { r.run(); }
            @Override public void changedUpdate(DocumentEvent e) { r.run(); }
        });
    }

    private static void clearErrorOnType(FormField f, Banner banner) {
        onChange(f, () -> {
            f.setError(null);
            banner.hideMessage();
        });
    }

    // ---------- 內部元件 ----------

    /** 表單上方的紅色錯誤提示條（下方留 12px 空白，和欄位隔開） */
    private static class Banner extends JPanel {
        private final JLabel text = Theme.label(" ", Font.PLAIN, 13, Theme.DANGER);

        Banner() {
            super(new BorderLayout());
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(0, 0, 12, 0));
            RoundedPanel box = new RoundedPanel(new BorderLayout(), 10, 12);
            box.setBackground(Theme.DANGER_BG);
            box.setBorderColor(new Color(0xFCA5A5));
            box.add(text, BorderLayout.CENTER);
            add(box, BorderLayout.CENTER);
            setAlignmentX(LEFT_ALIGNMENT);
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 56));
            setVisible(false);
        }

        void showError(String msg) {
            text.setText(msg);
            setVisible(true);
            revalidate();
        }

        void hideMessage() {
            if (isVisible()) {
                setVisible(false);
                revalidate();
            }
        }
    }

    /** 密碼強度條：依長度與字元種類給 0～4 分 */
    private static class StrengthBar extends JPanel {
        private int score;
        private final JLabel label = Theme.label(" ", Font.PLAIN, 12, Theme.MUTED);

        StrengthBar() {
            super(new BorderLayout(10, 0));
            setOpaque(false);
            setAlignmentX(LEFT_ALIGNMENT);
            setBorder(BorderFactory.createEmptyBorder(2, 2, 0, 2));
            JComponent bars = new JComponent() {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int gap = 6;
                    int w = (getWidth() - gap * 3) / 4;
                    for (int i = 0; i < 4; i++) {
                        g2.setColor(i < score ? color() : Theme.BORDER);
                        g2.fillRoundRect(i * (w + gap), (getHeight() - 5) / 2, w, 5, 5, 5);
                    }
                    g2.dispose();
                }
            };
            bars.setPreferredSize(new Dimension(200, 12));
            label.setPreferredSize(new Dimension(64, 16));
            add(bars, BorderLayout.CENTER);
            add(label, BorderLayout.EAST);
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 18));
        }

        private Color color() {
            switch (score) {
                case 1: return Theme.DANGER;
                case 2: return new Color(0xF59E0B);
                case 3: return new Color(0x22C55E);
                default: return Theme.SUCCESS;
            }
        }

        void update(String pw) {
            int s = 0;
            if (pw.length() >= 8) s++;
            if (pw.length() >= 12) s++;
            if (pw.matches(".*[a-z].*") && pw.matches(".*[A-Z].*")) s++;
            if (pw.matches(".*[0-9].*") && pw.matches(".*[^A-Za-z0-9].*")) s++;
            if (!pw.isEmpty() && s == 0) s = 1;
            score = s;
            String[] names = {" ", "弱", "普通", "良好", "很強"};
            label.setText(names[s]);
            label.setForeground(s == 0 ? Theme.MUTED : color());
            repaint();
        }
    }
}
