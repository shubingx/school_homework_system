package homework.common.model;

/**
 * 課程：由教師建立，作業都掛在課程底下。
 * 學生要「修」這門課（在選課名單裡）才看得到課程裡的作業。
 */
public class Course {
    private final String id;
    private String name;
    private final String teacherId;
    /**
     * 課程代碼：學生輸入這組代碼就能自己加入課程。
     * 空字串或 null 代表教師沒有開放代碼加入（只能由教師把學生加進來）。
     */
    private String joinCode;

    public Course(String id, String name, String teacherId, String joinCode) {
        this.id = id;
        this.name = name;
        this.teacherId = teacherId;
        this.joinCode = joinCode;
    }

    /** 是否開放用課程代碼加入 */
    public boolean isJoinCodeEnabled() {
        return joinCode != null && !joinCode.isEmpty();
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public String getTeacherId() { return teacherId; }
    public String getJoinCode() { return joinCode; }

    public void setName(String name) { this.name = name; }
    public void setJoinCode(String joinCode) { this.joinCode = joinCode; }

    @Override
    public String toString() {
        return name + "（" + id + "）";
    }
}
