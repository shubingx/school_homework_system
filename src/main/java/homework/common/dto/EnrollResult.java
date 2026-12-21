package homework.common.dto;

import java.util.ArrayList;
import java.util.List;

/** 加入學生的結果：哪些成功、哪些本來就在課程裡、哪些學號找不到 */
public class EnrollResult {
    public List<String> added = new ArrayList<>();
    public List<String> alreadyIn = new ArrayList<>();
    /** 系統裡沒有這個帳號 */
    public List<String> notFound = new ArrayList<>();
    /** 帳號存在但不是學生（例如教師帳號） */
    public List<String> notStudent = new ArrayList<>();
}
