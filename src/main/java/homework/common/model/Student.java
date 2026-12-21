package homework.common.model;

/** 學生：瀏覽作業、繳交、撤回、查詢自己的繳交紀錄 */
public class Student extends User {

    public Student(String id, String name, String passwordHash) {
        super(id, name, passwordHash);
    }

    @Override
    public Role getRole() { return Role.STUDENT; }

    @Override
    public void displayMenu(MenuHost host) {
        host.showStudentMenu(this);
    }
}
