package homework.common.dto;

import java.time.LocalDateTime;

/** 教師新增或修改作業時送出的表單 */
public class AssignmentForm {
    public String title;
    /** 作業要發布到哪一門課程（課程編號） */
    public String courseId;
    public String description;
    public LocalDateTime dueTime;
    public int maxSizeMb;
    public boolean allowLate;
}
