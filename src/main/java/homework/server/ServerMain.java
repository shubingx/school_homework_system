package homework.server;

import java.time.Clock;
import java.time.ZoneId;

/**
 * 後端進入點：java -cp campus-submit.jar homework.server.ServerMain
 * 設定請見 ServerConfig（環境變數）。
 */
public class ServerMain {
    public static void main(String[] args) throws Exception {
        ServerConfig config = ServerConfig.fromEnv();
        ServerApp app;
        try {
            app = new ServerApp(config, Clock.system(ZoneId.of(config.timeZone)));
        } catch (IllegalArgumentException | homework.common.exception.StorageException e) {
            // 設定錯誤：只印出看得懂的說明，不印一大串例外堆疊
            System.err.println("後端無法啟動：" + e.getMessage());
            System.exit(1);
            return;
        }
        app.start();
        System.out.println("作業繳交系統後端已啟動：http://localhost:" + app.getPort());
        Runtime.getRuntime().addShutdownHook(new Thread(app::stop));
    }
}
