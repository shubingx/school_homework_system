package homework.common.model;

/** 單筆繳交的狀態 */
public enum SubmissionStatus {
    ON_TIME("準時"),
    LATE("遲交");

    private final String label;

    SubmissionStatus(String label) { this.label = label; }

    public String getLabel() { return label; }
}
