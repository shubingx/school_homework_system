package homework.client.ui;

import homework.common.model.Grade;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.SpinnerNumberModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;

/**
 * 教師評分對話框：分數（0～100）＋ 評語。
 * 已經有成績時會帶入原本的分數，並多一個「清除成績」按鈕（清除後學生可以重交）。
 * 對話框只負責收集輸入，真正送出給後端由 TeacherFrame 處理。
 */
public class GradeDialog extends JDialog {
    /** 使用者按了哪個按鈕 */
    public enum Result { CANCEL, SAVE, CLEAR }

    private final JSpinner score;
    private final JTextArea comment = new JTextArea(6, 30);
    private Result result = Result.CANCEL;

    public GradeDialog(JFrame owner, String studentLabel, String fileName, Grade current) {
        super(owner, "評分", true);
        score = new JSpinner(new SpinnerNumberModel(
                current == null ? 80 : current.getScore(), Grade.MIN_SCORE, Grade.MAX_SCORE, 1));
        score.setMaximumSize(new Dimension(120, 36));
        comment.setText(current == null ? "" : current.getComment());
        comment.setLineWrap(true);
        comment.setWrapStyleWord(true);
        comment.setFont(Theme.font(Font.PLAIN, 14));

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBackground(Theme.SURFACE);
        form.setBorder(BorderFactory.createEmptyBorder(22, 26, 8, 26));
        JLabel who = Theme.label(studentLabel, Font.BOLD, 18, Theme.TEXT);
        UiUtil.safe(who); // 學生姓名、檔名是別人輸入的，關閉 HTML
        JLabel file = Theme.label("繳交檔案：" + fileName, Font.PLAIN, 13, Theme.MUTED);
        UiUtil.safe(file); // 學生姓名、檔名是別人輸入的，關閉 HTML
        JLabel scoreLabel = Theme.label("分數（" + Grade.MIN_SCORE + "～" + Grade.MAX_SCORE + "）",
                Font.BOLD, 13, Theme.TEXT);
        JLabel commentLabel = Theme.label("評語（選填，最多 " + Grade.COMMENT_MAX + " 字，學生看得到）",
                Font.BOLD, 13, Theme.TEXT);
        JScrollPane commentScroll = new JScrollPane(comment);
        for (javax.swing.JComponent c : new javax.swing.JComponent[]{who, file, scoreLabel, score,
                commentLabel, commentScroll}) {
            c.setAlignmentX(LEFT_ALIGNMENT);
        }
        form.add(who);
        form.add(Box.createVerticalStrut(4));
        form.add(file);
        form.add(Box.createVerticalStrut(16));
        form.add(scoreLabel);
        form.add(Box.createVerticalStrut(6));
        form.add(score);
        form.add(Box.createVerticalStrut(14));
        form.add(commentLabel);
        form.add(Box.createVerticalStrut(6));
        form.add(commentScroll);
        form.add(Box.createVerticalStrut(6));
        form.add(Theme.label("評分後學生就不能重交或撤回；要讓學生重交，請按「清除成績」。",
                Font.PLAIN, 12, Theme.MUTED));

        JButton cancel = Theme.secondaryButton("取消");
        JButton save = Theme.primaryButton("儲存成績");
        cancel.addActionListener(e -> dispose());
        save.addActionListener(e -> close(Result.SAVE));
        JPanel buttons = new JPanel(new BorderLayout());
        buttons.setBackground(Theme.SURFACE);
        buttons.setBorder(BorderFactory.createEmptyBorder(8, 26, 20, 26));
        if (current != null) {
            JButton clear = Theme.dangerButton("清除成績");
            clear.addActionListener(e -> close(Result.CLEAR));
            buttons.add(clear, BorderLayout.WEST);
        }
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        right.setOpaque(false);
        right.add(cancel);
        right.add(save);
        buttons.add(right, BorderLayout.EAST);

        getContentPane().setBackground(Theme.SURFACE);
        setLayout(new BorderLayout());
        add(form, BorderLayout.CENTER);
        add(buttons, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(save);
        setSize(480, 470);
        setLocationRelativeTo(owner);
    }

    private void close(Result r) {
        try {
            score.commitEdit(); // 使用者直接打數字沒按 Enter 時，也要拿到打的值
        } catch (java.text.ParseException e) {
            UiUtil.showError(this, "分數要是 " + Grade.MIN_SCORE + "～" + Grade.MAX_SCORE + " 的整數");
            return;
        }
        result = r;
        dispose();
    }

    public Result getResult() { return result; }

    public int getScore() { return (Integer) score.getValue(); }

    public String getComment() { return comment.getText().trim(); }
}
