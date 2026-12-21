package homework.common.model;

/** 作業狀態 */
public enum AssignmentStatus {
    OPEN("開放繳交"),
    LATE_ALLOWED("已截止（可遲交）"),
    CLOSED("已截止");

    private final String label;

    AssignmentStatus(String label) { this.label = label; }

    public String getLabel() { return label; }
}
