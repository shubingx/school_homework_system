package homework.client.ui;

import homework.client.api.ApiClient;
import homework.common.model.MenuHost;
import homework.common.model.Student;
import homework.common.model.Teacher;

/** MenuHost 的 Swing 實作：User.displayMenu() 會依身分呼叫其中一個方法 */
public class SwingMenuHost implements MenuHost {
    private final ApiClient api;
    private final String serverUrl;

    public SwingMenuHost(ApiClient api, String serverUrl) {
        this.api = api;
        this.serverUrl = serverUrl;
    }

    @Override
    public void showStudentMenu(Student student) {
        new StudentFrame(api, student, serverUrl).setVisible(true);
    }

    @Override
    public void showTeacherMenu(Teacher teacher) {
        new TeacherFrame(api, teacher, serverUrl).setVisible(true);
    }
}
