package homework.client.ui;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/** 數字統計小卡片，例如「待繳交 2」 */
public class StatCard extends RoundedPanel {
    private final JLabel value = Theme.label("-", Font.BOLD, 26, Theme.TEXT);

    public StatCard(String title, Color accent) {
        super(new BorderLayout(14, 0), 16);
        JComponent bar = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(accent);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 4, 4);
                g2.dispose();
            }
        };
        bar.setPreferredSize(new Dimension(4, 40));
        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        text.add(Theme.label(title, Font.PLAIN, 13, Theme.MUTED));
        text.add(value);
        add(bar, BorderLayout.WEST);
        add(text, BorderLayout.CENTER);
        setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
    }

    public void setValue(String v) {
        value.setText(v);
    }
}
