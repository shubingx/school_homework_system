package homework.client.ui;

import homework.client.api.ApiClient;
import homework.common.model.Role;
import homework.common.model.User;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.BoxLayout;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/** 主畫面最上方的標題列：Logo、系統名稱、使用者頭像與身分、修改密碼、登出 */
public class AppHeader extends JPanel {

    public AppHeader(JFrame owner, ApiClient api, User user, String serverUrl, String subtitle) {
        super(new BorderLayout());
        setBackground(Theme.SURFACE);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(12, 24, 12, 24)));

        // 左邊：Logo + 系統名稱
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        left.setOpaque(false);
        left.add(new BrandPanel.Logo(40, false));
        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        titles.add(Theme.label("校園作業繳交系統", Font.BOLD, 17, Theme.TEXT));
        titles.add(Theme.label(subtitle, Font.PLAIN, 12, Theme.MUTED));
        left.add(titles);

        // 右邊：頭像、姓名、身分標籤、按鈕
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        right.setOpaque(false);
        right.add(new Avatar(user.getName(), 36));
        JPanel who = new JPanel();
        who.setOpaque(false);
        who.setLayout(new BoxLayout(who, BoxLayout.Y_AXIS));
        who.add(Theme.label(user.getName(), Font.BOLD, 14, Theme.TEXT));
        who.add(Theme.label(user.getId(), Font.PLAIN, 12, Theme.MUTED));
        right.add(who);
        boolean teacher = user.getRole() == Role.TEACHER;
        right.add(UiUtil.badge(user.getRole().getLabel(),
                teacher ? new Color(0x6D28D9) : Theme.INFO, teacher ? new Color(0xEDE9FE) : Theme.INFO_BG));
        right.add(Box.createHorizontalStrut(8));

        JButton password = Theme.secondaryButton("修改密碼");
        password.addActionListener(e -> new ChangePasswordDialog(owner, api).setVisible(true));
        JButton logout = Theme.secondaryButton("登出");
        logout.addActionListener(e -> {
            logout.setEnabled(false);
            // 通知伺服器讓 token 失效（在背景執行，不讓畫面卡住）
            UiUtil.runAsync(owner, () -> {
                api.logout();
                return null;
            }, x -> {
                owner.dispose();
                new LoginFrame(serverUrl).setVisible(true);
            });
        });
        password.setFocusable(false);
        logout.setFocusable(false);
        right.add(password);
        right.add(logout);

        add(left, BorderLayout.WEST);
        add(right, BorderLayout.EAST);
    }

    /** 圓形頭像：顯示姓名的第一個字 */
    public static class Avatar extends JComponent {
        private final String letter;
        private final int size;

        public Avatar(String name, int size) {
            this.letter = name == null || name.isEmpty() ? "?" : name.substring(0, name.offsetByCodePoints(0, 1));
            this.size = size;
            setPreferredSize(new Dimension(size, size));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(new Color(0xE0E7FF));
            g2.fillOval(0, 0, size, size);
            g2.setColor(Theme.PRIMARY_DARK);
            g2.setFont(Theme.font(Font.BOLD, size * 0.42f));
            FontMetrics fm = g2.getFontMetrics();
            int x = (size - fm.stringWidth(letter)) / 2;
            int y = (size - fm.getHeight()) / 2 + fm.getAscent();
            g2.drawString(letter, x, y);
            g2.dispose();
        }
    }
}
