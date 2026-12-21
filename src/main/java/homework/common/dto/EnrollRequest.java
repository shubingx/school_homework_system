package homework.common.dto;

import java.util.ArrayList;
import java.util.List;

/** 教師把學生加入課程：可以一次送很多個學號（匯入名單） */
public class EnrollRequest {
    public List<String> studentIds = new ArrayList<>();

    public EnrollRequest() { }

    public EnrollRequest(List<String> studentIds) {
        this.studentIds = studentIds;
    }
}
