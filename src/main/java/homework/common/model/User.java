package homework.common.model;

/**
 * 使用者抽象類別：學生與教師的共同父類別。
 * 示範「封裝」（欄位 + getter）與「多型」（displayMenu 由子類別實作）。
 */
public abstract class User {
    protected final String id;
    protected String name;
    /** 密碼的 PBKDF2 雜湊值（加鹽），只在後端使用，不會傳給前端 */
    protected String passwordHash;
    /**
     * 登入版本號：寫在 token 裡。登出或改密碼時 +1，舊的 token 就全部失效。
     * （token 是無狀態的，伺服器沒存 token，所以用這個方法讓它「作廢」）
     */
    protected int sessionVersion;

    protected User(String id, String name, String passwordHash) {
        this.id = id;
        this.name = name;
        this.passwordHash = passwordHash;
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public int getSessionVersion() { return sessionVersion; }
    public void setSessionVersion(int sessionVersion) { this.sessionVersion = sessionVersion; }

    /** 角色（STUDENT / TEACHER） */
    public abstract Role getRole();

    /**
     * 顯示此身分的主選單。學生與教師會開啟不同的視窗，
     * 呼叫端只要寫 user.displayMenu(host)，不必用 if 判斷身分（多型）。
     */
    public abstract void displayMenu(MenuHost host);

    /** 依角色建立對應的子類別物件（工廠方法） */
    public static User create(String id, String name, Role role, String passwordHash) {
        if (role == Role.TEACHER) {
            return new Teacher(id, name, passwordHash);
        }
        return new Student(id, name, passwordHash);
    }

    @Override
    public String toString() {
        return name + " (" + id + ")";
    }
}
