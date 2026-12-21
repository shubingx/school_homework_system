package homework.client.ui;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.RenderingHints;

/** 白色圓角「卡片」容器：畫出圓角背景與淡灰色外框 */
public class RoundedPanel extends JPanel {
    private final int arc;
    private Color borderColor = Theme.BORDER;

    public RoundedPanel(LayoutManager layout, int padding) {
        this(layout, padding, 16);
    }

    public RoundedPanel(LayoutManager layout, int padding, int arc) {
        super(layout);
        this.arc = arc;
        setOpaque(false);
        setBackground(Theme.SURFACE);
        setBorder(BorderFactory.createEmptyBorder(padding, padding, padding, padding));
    }

    public void setBorderColor(Color c) {
        this.borderColor = c;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(getBackground());
        g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
        if (borderColor != null) {
            g2.setColor(borderColor);
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
        }
        g2.dispose();
        super.paintComponent(g);
    }
}
