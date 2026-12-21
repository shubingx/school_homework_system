package homework.common.dto;

/** 選課名單中的一位學生（列出「可加入的學生」時，enrolled 表示他是否已經在課程裡） */
public class CourseMember {
    public String studentId;
    public String studentName;
    public boolean enrolled;
}
