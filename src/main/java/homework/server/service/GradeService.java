package homework.server.service;

import homework.common.dto.GradeForm;
import homework.common.exception.NotFoundException;
import homework.common.exception.SubmissionException;
import homework.common.exception.ValidationException;
import homework.common.model.Assignment;
import homework.common.model.Grade;
import homework.common.model.Submission;
import homework.common.model.Teacher;
import homework.server.repository.CsvRepository;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * 評分：教師幫學生的繳交打分數（0～100）、寫評語，也可以清除成績。
 *
 * 規則：
 *   - 只有這份作業的教師可以評分（別的老師不行，學生更不行）
 *   - 學生要有繳交才能評分
 *   - 評分之後學生不能重交或撤回（檢查寫在 SubmissionService）；要讓學生重交，老師先「清除成績」
 */
public class GradeService {
    private final CsvRepository repository;
    private final Clock clock;

    public GradeService(CsvRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /** 評分或修改分數（同一位學生再評一次就覆蓋） */
    public Grade grade(Teacher teacher, String assignmentId, String studentId, GradeForm form)
            throws SubmissionException {
        int score = checkScore(form);
        String comment = checkComment(form.comment);
        LocalDateTime now = LocalDateTime.now(clock).withNano(0);
        return repository.transaction(data -> {
            Assignment a = AssignmentService.findOwned(data, teacher, assignmentId);
            Submission s = data.submissions.get(Submission.key(a.getId(), studentId));
            if (s == null) throw new NotFoundException(studentId + " 還沒有繳交這份作業，不能評分");
            Grade g = new Grade(a.getId(), studentId, score, comment, now);
            data.grades.put(g.key(), g);
            data.markGradesChanged();
            return g;
        });
    }

    /** 清除成績：學生就又可以重交或撤回 */
    public void removeGrade(Teacher teacher, String assignmentId, String studentId) throws SubmissionException {
        repository.transaction(data -> {
            Assignment a = AssignmentService.findOwned(data, teacher, assignmentId);
            if (data.grades.remove(Submission.key(a.getId(), studentId)) == null) {
                throw new NotFoundException(studentId + " 這份作業還沒有成績");
            }
            data.markGradesChanged();
            return null;
        });
    }

    private static int checkScore(GradeForm form) throws ValidationException {
        if (form == null || form.score == null) throw new ValidationException("請輸入分數");
        if (form.score < Grade.MIN_SCORE || form.score > Grade.MAX_SCORE) {
            throw new ValidationException("分數要介於 " + Grade.MIN_SCORE + "～" + Grade.MAX_SCORE + " 分");
        }
        return form.score;
    }

    private static String checkComment(String comment) throws ValidationException {
        if (comment == null) return "";
        String c = comment.trim().replace("\r\n", "\n");
        if (c.codePointCount(0, c.length()) > Grade.COMMENT_MAX) {
            throw new ValidationException("評語最多 " + Grade.COMMENT_MAX + " 個字");
        }
        for (char ch : c.toCharArray()) {
            if (Character.isISOControl(ch) && ch != '\n' && ch != '\t') {
                throw new ValidationException("評語不能包含特殊控制字元");
            }
        }
        return c;
    }
}
