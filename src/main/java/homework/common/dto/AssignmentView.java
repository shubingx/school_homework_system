package homework.common.dto;

import homework.common.model.Assignment;
import homework.common.model.AssignmentStatus;
import homework.common.model.Grade;
import homework.common.model.Submission;

/** 作業列表中的一列：作業本身 + 依登入者計算的附加資訊 */
public class AssignmentView {
    public Assignment assignment;
    /** 依伺服器時間計算的狀態 */
    public AssignmentStatus status;
    /** 學生登入時：自己的繳交紀錄（未繳交為 null） */
    public Submission mySubmission;
    /** 學生登入時：自己的成績（老師還沒評分為 null） */
    public Grade myGrade;
    /** 教師登入時：已繳交人數／學生總數 */
    public int submittedCount;
    public int studentCount;
    /** 教師登入時：已評分人數 */
    public int gradedCount;
}
