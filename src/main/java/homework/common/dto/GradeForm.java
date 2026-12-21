package homework.common.dto;

/** PUT /api/assignments/{作業ID}/grades/{學號}：教師送出的分數與評語 */
public class GradeForm {
    /** 0～100 的整數；用 Integer 而不是 int，才分得出「沒填」和「0 分」 */
    public Integer score;
    public String comment;

    public GradeForm() { }

    public GradeForm(Integer score, String comment) {
        this.score = score;
        this.comment = comment;
    }
}
