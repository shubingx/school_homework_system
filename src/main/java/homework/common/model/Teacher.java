package homework.common.model;

/** 教師：建立、修改、刪除作業，查看繳交名單並匯出 CSV */
public class Teacher extends User {

    public Teacher(String id, String name, String passwordHash) {
        super(id, name, passwordHash);
    }

    @Override
    public Role getRole() { return Role.TEACHER; }

    @Override
    public void displayMenu(MenuHost host) {
        host.showTeacherMenu(this);
    }
}
