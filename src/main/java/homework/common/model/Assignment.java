package homework.common.model;

import java.time.LocalDateTime;

/** 作業：由教師在某門課程底下建立，修這門課的學生在截止時間前繳交檔案 */
public class Assignment implements Comparable<Assignment> {
    private final String id;
    private String title;
    /** 所屬課程的編號（例如 C001），存在 assignments.csv */
    private String courseId;
    /** 課程名稱：只是方便畫面顯示，讀檔時由課程資料填入，不存進 assignments.csv */
    private String courseName;
    private String description;
    private LocalDateTime dueTime;
    /** 單一檔案大小上限（MB） */
    private int maxSizeMb;
    /** 截止後是否接受遲交 */
    private boolean allowLate;
    private final String teacherId;

    public Assignment(String id, String title, String courseId, String description,
                      LocalDateTime dueTime, int maxSizeMb, boolean allowLate, String teacherId) {
        this.id = id;
        this.title = title;
        this.courseId = courseId;
        this.description = description;
        this.dueTime = dueTime;
        this.maxSizeMb = maxSizeMb;
        this.allowLate = allowLate;
        this.teacherId = teacherId;
    }

    /**
     * 真正關閉的時間。截止時間只存到「分」，畫面上寫「23:59 截止」，
     * 一般人的理解是 23:59 這一分鐘都還可以交，所以要到下一分鐘（00:00:00）才關閉。
     */
    public LocalDateTime getCloseTime() {
        return dueTime.plusMinutes(1);
    }

    /** 依現在時間計算作業狀態 */
    public AssignmentStatus getStatus(LocalDateTime now) {
        if (now.isBefore(getCloseTime())) {
            return AssignmentStatus.OPEN;
        }
        return allowLate ? AssignmentStatus.LATE_ALLOWED : AssignmentStatus.CLOSED;
    }

    public long getMaxSizeBytes() {
        return maxSizeMb * 1024L * 1024L;
    }

    /** 依截止時間排序（早的在前） */
    @Override
    public int compareTo(Assignment other) {
        return this.dueTime.compareTo(other.dueTime);
    }

    public String getId() { return id; }
    public String getTitle() { return title; }
    public String getCourseId() { return courseId; }
    public String getCourseName() { return courseName == null ? courseId : courseName; }
    public String getDescription() { return description; }
    public LocalDateTime getDueTime() { return dueTime; }
    public int getMaxSizeMb() { return maxSizeMb; }
    public boolean isAllowLate() { return allowLate; }
    public String getTeacherId() { return teacherId; }

    public void setTitle(String title) { this.title = title; }
    public void setCourseId(String courseId) { this.courseId = courseId; }
    public void setCourseName(String courseName) { this.courseName = courseName; }
    public void setDescription(String description) { this.description = description; }
    public void setDueTime(LocalDateTime dueTime) { this.dueTime = dueTime; }
    public void setMaxSizeMb(int maxSizeMb) { this.maxSizeMb = maxSizeMb; }
    public void setAllowLate(boolean allowLate) { this.allowLate = allowLate; }

    @Override
    public String toString() {
        return "[" + getCourseName() + "] " + title;
    }
}
