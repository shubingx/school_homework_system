package homework.common.dto;

import homework.common.model.Course;

/** 課程列表中的一列：課程本身 + 附加資訊 */
public class CourseView {
    public Course course;
    /** 授課教師姓名 */
    public String teacherName;
    /** 修課學生人數 */
    public int studentCount;
    /** 課程裡的作業數 */
    public int assignmentCount;
}
