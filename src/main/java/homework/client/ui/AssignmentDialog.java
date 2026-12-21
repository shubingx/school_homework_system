package homework.client.ui;

import homework.common.TimeFormat;
import homework.common.dto.AssignmentForm;
import homework.common.model.Assignment;
import homework.common.model.Course;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;

/** 新增／修改作業的對話框。按「確定」後用 getForm() 取得輸入的表單。 */
public class AssignmentDialog extends JDialog {
    private final JTextField titleField = new JTextField(28);
    private final JComboBox<Course> courseBox = UiUtil.safeCombo(new JComboBox<>());
    private final JTextArea descArea = new JTextArea(4, 28);
    private final JTextField dueField = new JTextField(16);
    private final JSpinner sizeSpinner = new JSpinner(new SpinnerNumberModel(20, 1, 1024, 1));
    private final JCheckBox allowLateBox = new JCheckBox("截止後仍接受遲交（標記為遲交）");
    private AssignmentForm form;

    /**
     * @param courses         老師開的課程（作業要發布到其中一門）
     * @param defaultCourseId 新增時預設選哪一門課（可為 null）
     */
    public AssignmentDialog(JFrame owner, Assignment existing, List<Course> courses, String defaultCourseId) {
        super(owner, existing == null ? "新增作業" : "修改作業", true);
        descArea.setLineWrap(true);
        for (Course c : courses) {
            courseBox.addItem(c);
        }
        String selectId = existing != null ? existing.getCourseId() : defaultCourseId;
        for (Course c : courses) {
            if (c.getId().equals(selectId)) courseBox.setSelectedItem(c);
        }

        if (existing != null) {
            titleField.setText(existing.getTitle());
            descArea.setText(existing.getDescription());
            dueField.setText(TimeFormat.minute(existing.getDueTime()));
            sizeSpinner.setValue(existing.getMaxSizeMb());
            allowLateBox.setSelected(existing.isAllowLate());
        } else {
            LocalDateTime defaultDue = LocalDateTime.now().plusDays(7).withHour(23).withMinute(59);
            dueField.setText(TimeFormat.minute(defaultDue));
        }

        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(20, 22, 10, 22));
        panel.setBackground(Theme.SURFACE);
        allowLateBox.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.NORTHWEST;
        addRow(panel, c, 0, "作業標題：", titleField);
        addRow(panel, c, 1, "發布到課程：", courseBox);
        addRow(panel, c, 2, "作業說明：", new JScrollPane(descArea));
        addRow(panel, c, 3, "截止時間（yyyy-MM-dd HH:mm）：", dueField);
        addRow(panel, c, 4, "檔案大小上限（MB）：", sizeSpinner);
        c.gridx = 1; c.gridy = 5;
        panel.add(allowLateBox, c);

        JButton ok = Theme.primaryButton("確定");
        JButton cancel = Theme.secondaryButton("取消");
        ok.addActionListener(e -> onOk());
        cancel.addActionListener(e -> dispose());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setBackground(Theme.SURFACE);
        buttons.setBorder(BorderFactory.createEmptyBorder(6, 22, 18, 22));
        buttons.add(cancel);
        buttons.add(ok);
        getRootPane().setDefaultButton(ok);

        setLayout(new BorderLayout());
        add(panel, BorderLayout.CENTER);
        add(buttons, BorderLayout.SOUTH);
        pack();
        setLocationRelativeTo(owner);
    }

    private void addRow(JPanel panel, GridBagConstraints c, int row, String label, Component field) {
        c.gridx = 0; c.gridy = row;
        panel.add(Theme.label(label, java.awt.Font.BOLD, 13, Theme.TEXT), c);
        c.gridx = 1;
        panel.add(field, c);
    }

    private void onOk() {
        LocalDateTime due;
        try {
            due = LocalDateTime.parse(dueField.getText().trim(), TimeFormat.MINUTE);
        } catch (DateTimeParseException ex) {
            UiUtil.showError(this, "截止時間格式錯誤，請輸入例如 2026-12-31 23:59");
            return;
        }
        if (titleField.getText().trim().isEmpty()) {
            UiUtil.showError(this, "請輸入作業標題");
            return;
        }
        Course course = (Course) courseBox.getSelectedItem();
        if (course == null) {
            UiUtil.showError(this, "請選擇要發布到哪一門課程");
            return;
        }
        AssignmentForm f = new AssignmentForm();
        f.title = titleField.getText();
        f.courseId = course.getId();
        f.description = descArea.getText();
        f.dueTime = due;
        f.maxSizeMb = (Integer) sizeSpinner.getValue();
        f.allowLate = allowLateBox.isSelected();
        form = f;
        dispose();
    }

    /** 使用者按「確定」才有值，按「取消」回傳 null */
    public AssignmentForm getForm() {
        return form;
    }
}
