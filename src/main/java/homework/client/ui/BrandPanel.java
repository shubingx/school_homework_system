package homework.client.ui;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;

/** 登入畫面左半邊的品牌區：漸層背景、Logo、標語與功能特色 */
public class BrandPanel extends JPanel {

    public BrandPanel() {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(56, 48, 40, 48));
        setPreferredSize(new Dimension(420, 600));

        add(new Logo(64));
        add(Box.createVerticalStrut(28));
        add(text("校園作業繳交系統", Font.BOLD, 30, Color.WHITE));
        add(Box.createVerticalStrut(6));
        add(text("Campus Homework Hub", Font.PLAIN, 15, new Color(255, 255, 255, 190)));
        add(Box.createVerticalStrut(36));
        add(feature("截止時間自動把關，遲交一目了然"));
        add(Box.createVerticalStrut(14));
        add(feature("檔案安全上傳，支援雲端 S3 儲存"));
        add(Box.createVerticalStrut(14));
        add(feature("老師一鍵查看名單、匯出成績表"));
        add(Box.createVerticalGlue());
    }

    private static JLabel text(String s, int style, float size, Color color) {
        JLabel l = Theme.label(s, style, size, color);
        l.setAlignmentX(LEFT_ALIGNMENT);
        return l;
    }

    /** 一行功能特色：前面一個打勾的小圓圈 */
    private static JComponent feature(String s) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        row.setOpaque(false);
        row.setAlignmentX(LEFT_ALIGNMENT);
        JComponent dot = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(255, 255, 255, 50));
                g2.fillOval(0, 0, 22, 22);
                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawPolyline(new int[]{6, 10, 16}, new int[]{11, 15, 7}, 3);
                g2.dispose();
            }
        };
        dot.setPreferredSize(new Dimension(22, 22));
        row.add(dot);
        row.add(Box.createHorizontalStrut(12));
        row.add(text(s, Font.PLAIN, 15, new Color(255, 255, 255, 235)));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
        return row;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int w = getWidth();
        int h = getHeight();
        g2.setPaint(new GradientPaint(0, 0, Theme.PRIMARY, w, h, Theme.ACCENT));
        g2.fillRect(0, 0, w, h);
        // 裝飾用的半透明圓形
        g2.setColor(new Color(255, 255, 255, 22));
        g2.fillOval(w - 220, -120, 360, 360);
        g2.setColor(new Color(255, 255, 255, 16));
        g2.fillOval(-140, h - 220, 320, 320);
        g2.setColor(new Color(255, 255, 255, 12));
        g2.fillOval(w - 140, h - 160, 200, 200);
        g2.dispose();
    }

    /** 程式畫出來的 Logo：一張文件加上打勾，不需要額外的圖片檔 */
    public static class Logo extends JComponent {
        private final int size;
        private final boolean onDark;

        public Logo(int size) {
            this(size, true);
        }

        /** onDark：放在深色（漸層）背景上用半透明底，放在白色背景上用主色底 */
        public Logo(int size, boolean onDark) {
            this.size = size;
            this.onDark = onDark;
            Dimension d = new Dimension(size, size);
            setPreferredSize(d);
            setMaximumSize(d);
            setAlignmentX(LEFT_ALIGNMENT);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            float s = size / 64f;
            g2.scale(s, s);
            if (onDark) {
                g2.setColor(new Color(255, 255, 255, 45));
            } else {
                g2.setPaint(new GradientPaint(0, 0, Theme.PRIMARY, 64, 64, Theme.ACCENT));
            }
            g2.fillRoundRect(0, 0, 64, 64, 18, 18);
            // 文件
            Path2D doc = new Path2D.Float();
            doc.moveTo(18, 12);
            doc.lineTo(38, 12);
            doc.lineTo(48, 22);
            doc.lineTo(48, 52);
            doc.lineTo(18, 52);
            doc.closePath();
            g2.setColor(Color.WHITE);
            g2.fill(doc);
            g2.setColor(new Color(0xC7D2FE));
            Path2D fold = new Path2D.Float();
            fold.moveTo(38, 12);
            fold.lineTo(38, 22);
            fold.lineTo(48, 22);
            fold.closePath();
            g2.fill(fold);
            // 打勾
            g2.setColor(Theme.PRIMARY);
            g2.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.drawPolyline(new int[]{25, 31, 41}, new int[]{34, 40, 29}, 3);
            g2.dispose();
        }
    }
}
