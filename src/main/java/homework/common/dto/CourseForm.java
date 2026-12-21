package homework.common.dto;

/** 教師建立或修改課程時送出的資料 */
public class CourseForm {
    public String name;

    public CourseForm() { }

    public CourseForm(String name) {
        this.name = name;
    }
}
