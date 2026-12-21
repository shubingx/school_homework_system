package homework.common.model;

/**
 * 顯示主選單的「宿主」。前端（Swing）實作這個介面，
 * User.displayMenu() 透過多型決定要呼叫哪一個方法，
 * 讓 common 套件不必依賴任何 Swing 類別，後端也能共用 User 類別。
 */
public interface MenuHost {
    void showStudentMenu(Student student);

    void showTeacherMenu(Teacher teacher);
}
