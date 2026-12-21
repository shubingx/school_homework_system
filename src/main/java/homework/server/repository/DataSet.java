package homework.server.repository;

import homework.common.model.Assignment;
import homework.common.model.Course;
import homework.common.model.Grade;
import homework.common.model.Submission;
import homework.common.model.User;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 一次交易中讀進記憶體的所有資料（Java Collections：HashMap、HashSet）。
 * 修改後呼叫 markXxxChanged()，交易結束時只會寫回有變動的 CSV。
 */
public class DataSet {
    /** 帳號 → 使用者 */
    public final Map<String, User> users = new LinkedHashMap<>();
    /** 課程編號 → 課程 */
    public final Map<String, Course> courses = new LinkedHashMap<>();
    /** 選課紀錄，每一筆是「課程編號|學號」（用 Set，同一個學生不會重複加入同一門課） */
    public final Set<String> enrollments = new LinkedHashSet<>();
    /** 作業編號 → 作業 */
    public final Map<String, Assignment> assignments = new LinkedHashMap<>();
    /** 「作業編號|學號」→ 繳交紀錄 */
    public final Map<String, Submission> submissions = new LinkedHashMap<>();
    /** 「作業編號|學號」→ 成績 */
    public final Map<String, Grade> grades = new LinkedHashMap<>();

    boolean usersChanged;
    boolean coursesChanged;
    boolean enrollmentsChanged;
    boolean assignmentsChanged;
    boolean submissionsChanged;
    boolean gradesChanged;

    public void markUsersChanged() { usersChanged = true; }
    public void markCoursesChanged() { coursesChanged = true; }
    public void markEnrollmentsChanged() { enrollmentsChanged = true; }
    public void markAssignmentsChanged() { assignmentsChanged = true; }
    public void markSubmissionsChanged() { submissionsChanged = true; }
    public void markGradesChanged() { gradesChanged = true; }

    // ---------- 選課的小工具 ----------

    public static String enrollKey(String courseId, String studentId) {
        return courseId + "|" + studentId;
    }

    /** 學生有沒有修這門課 */
    public boolean isEnrolled(String courseId, String studentId) {
        return enrollments.contains(enrollKey(courseId, studentId));
    }

    /** 某門課的所有學生學號 */
    public List<String> studentIdsOf(String courseId) {
        List<String> ids = new ArrayList<>();
        String prefix = courseId + "|";
        for (String e : enrollments) {
            if (e.startsWith(prefix)) ids.add(e.substring(prefix.length()));
        }
        return ids;
    }

    /** 某位學生修的所有課程編號 */
    public Set<String> courseIdsOf(String studentId) {
        Set<String> ids = new LinkedHashSet<>();
        String suffix = "|" + studentId;
        for (String e : enrollments) {
            if (e.endsWith(suffix)) ids.add(e.substring(0, e.length() - suffix.length()));
        }
        return ids;
    }
}
