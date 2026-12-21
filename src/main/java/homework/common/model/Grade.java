package homework.common.model;

import java.time.LocalDateTime;

/**
 * 成績：教師對某位學生某份作業的繳交打的分數與評語。
 * 跟 Submission 一樣用「作業編號|學號」當唯一鍵，一位學生一份作業只有一筆成績。
 * 評分之後學生就不能再重交或撤回（避免老師改完才換檔案），要重交請老師先清除成績。
 */
public class Grade {
    public static final int MIN_SCORE = 0;
    public static final int MAX_SCORE = 100;
    public static final int COMMENT_MAX = 500;

    private final String assignmentId;
    private final String studentId;
    private final int score;
    private final String comment;
    private final LocalDateTime gradedAt;

    public Grade(String assignmentId, String studentId, int score, String comment, LocalDateTime gradedAt) {
        this.assignmentId = assignmentId;
        this.studentId = studentId;
        this.score = score;
        this.comment = comment == null ? "" : comment;
        this.gradedAt = gradedAt;
    }

    /** 是否及格（60 分以上） */
    public boolean isPassed() {
        return score >= 60;
    }

    public String getAssignmentId() { return assignmentId; }
    public String getStudentId() { return studentId; }
    public int getScore() { return score; }
    public String getComment() { return comment; }
    public LocalDateTime getGradedAt() { return gradedAt; }

    /** 跟繳交紀錄用同一種鍵 */
    public String key() {
        return Submission.key(assignmentId, studentId);
    }
}
