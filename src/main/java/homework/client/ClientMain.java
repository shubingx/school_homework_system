package homework.client;

import homework.client.ui.LoginFrame;
import homework.client.ui.Theme;

import javax.swing.SwingUtilities;

/**
 * 前端進入點：java -jar campus-submit.jar
 * 可用第一個參數指定預設的伺服器網址，例如 java -jar campus-submit.jar http://my-alb-123.elb.amazonaws.com
 */
public class ClientMain {
    public static void main(String[] args) {
        String server = args.length > 0 ? args[0] : "http://localhost:8080";
        SwingUtilities.invokeLater(() -> {
            Theme.install(); // 套用 FlatLaf 現代化外觀與字型
            new LoginFrame(server).setVisible(true);
        });
    }
}
