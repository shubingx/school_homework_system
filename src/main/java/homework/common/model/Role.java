package homework.common.model;

/** 使用者角色 */
public enum Role {
    STUDENT("學生"),
    TEACHER("教師");

    private final String label;

    Role(String label) { this.label = label; }

    public String getLabel() { return label; }
}
