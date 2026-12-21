package homework.client.ui;

import com.formdev.flatlaf.icons.FlatSearchIcon;
import homework.client.api.ApiClient;
import homework.common.TimeFormat;
import homework.common.dto.AssignmentView;
import homework.common.dto.CourseView;
import homework.common.model.Assignment;
import homework.common.model.AssignmentStatus;
import homework.common.model.Grade;
import homework.common.model.Student;
import homework.common.model.Submission;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** 學生主畫面：瀏覽／搜尋自己課程的作業、上傳、撤回、下載自己的檔案、查看成績與評語、查看繳交紀錄、用課程代碼加入課程 */
public class StudentFrame extends JFrame {
    private final ApiClient api;
    private final Student student;

    private final JTextField searchField = new JTextField(18);
    /** 課程篩選：第 0 項是「全部課程」，其餘對應 myCourses */
    private final JComboBox<String> courseFilter = UiUtil.safeCombo(new JComboBox<>());
    private List<CourseView> myCourses = new ArrayList<>();
    private boolean updatingFilter;
    private final DefaultTableModel courseModel =
            UiUtil.readOnlyModel("編號", "課程名稱", "授課教師", "作業數");
    private final DefaultTableModel assignmentModel =
            UiUtil.readOnlyModel("編號", "課程", "標題", "截止時間", "狀態", "我的繳交", "成績");
    private final JTable assignmentTable = UiUtil.singleSelectTable(assignmentModel);
    private final DefaultTableModel historyModel =
            UiUtil.readOnlyModel("作業編號", "檔名", "大小", "繳交時間", "狀態");
    private final StatCard todoCard = new StatCard("待繳交", Theme.PRIMARY);
    private final StatCard doneCard = new StatCard("已繳交", Theme.SUCCESS);
    private final StatCard closedCard = new StatCard("已截止未交", Theme.DANGER);
    private final DetailPanel detail = new DetailPanel();
    private List<AssignmentView> views = new ArrayList<>();

    public StudentFrame(ApiClient api, Student student, String serverUrl) {
        super("校園作業繳交系統 - 學生：" + student);
        this.api = api;
        this.student = student;
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1200, 760);
        setMinimumSize(new Dimension(1000, 640));
        setLocationRelativeTo(null);

        JPanel stats = new JPanel(new GridLayout(1, 3, 16, 0));
        stats.setOpaque(false);
        stats.add(todoCard);
        stats.add(doneCard);
        stats.add(closedCard);

        JTabbedPane tabs = new JTabbedPane();
        tabs.putClientProperty("FlatLaf.style", "tabType: underlined; font: bold");
        tabs.addTab("作業列表", buildAssignmentTab());
        tabs.addTab("我的繳交紀錄", buildHistoryTab());
        tabs.addTab("我的課程", buildCourseTab());
        tabs.addChangeListener(e -> {
            if (tabs.getSelectedIndex() == 1) loadHistory();
        });

        JPanel body = new JPanel(new BorderLayout(0, 16));
        body.setBackground(Theme.BACKGROUND);
        body.setBorder(BorderFactory.createEmptyBorder(20, 24, 20, 24));
        JPanel greeting = new JPanel(new BorderLayout());
        greeting.setOpaque(false);
        greeting.add(Theme.label("歡迎回來，" + student.getName(), Font.BOLD, 20, Theme.TEXT),
                BorderLayout.NORTH);
        greeting.add(stats, BorderLayout.CENTER);
        ((BorderLayout) greeting.getLayout()).setVgap(14);
        body.add(greeting, BorderLayout.NORTH);
        body.add(tabs, BorderLayout.CENTER);

        setLayout(new BorderLayout());
        add(new AppHeader(this, api, student, serverUrl, "學生專區"), BorderLayout.NORTH);
        add(body, BorderLayout.CENTER);
        loadCoursesThenAssignments();
    }

    private JPanel buildAssignmentTab() {
        searchField.putClientProperty("JTextField.placeholderText", "搜尋標題、課程或說明…");
        searchField.putClientProperty("JTextField.leadingIcon", new FlatSearchIcon());
        searchField.putClientProperty("JTextField.showClearButton", true);
        searchField.addActionListener(e -> loadAssignments());
        courseFilter.addActionListener(e -> {
            if (!updatingFilter) loadAssignments();
        });
        JButton searchButton = Theme.secondaryButton("搜尋");
        searchButton.addActionListener(e -> loadAssignments());
        JButton refresh = Theme.secondaryButton("重新整理");
        refresh.addActionListener(e -> loadCoursesThenAssignments());
        JButton join = Theme.primaryButton("＋ 加入課程");
        join.addActionListener(e -> doJoin());

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setOpaque(false);
        left.add(Theme.label("課程", Font.BOLD, 13, Theme.TEXT));
        left.add(courseFilter);
        left.add(searchField);
        left.add(searchButton);
        left.add(refresh);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        right.add(join);
        JPanel toolbar = new JPanel(new BorderLayout());
        toolbar.setOpaque(false);
        toolbar.setBorder(BorderFactory.createEmptyBorder(14, 0, 12, 0));
        toolbar.add(left, BorderLayout.WEST);
        toolbar.add(right, BorderLayout.EAST);

        UiUtil.useStatusPill(assignmentTable, 4);
        UiUtil.useStatusPill(assignmentTable, 5);
        int[] widths = {64, 130, 200, 140, 110, 90, 60};
        for (int i = 0; i < widths.length; i++) {
            assignmentTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        assignmentTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) detail.show(selected());
        });

        RoundedPanel tableCard = new RoundedPanel(new BorderLayout(), 1);
        tableCard.add(UiUtil.scroll(assignmentTable), BorderLayout.CENTER);
        tableCard.setPreferredSize(new Dimension(720, 400));
        detail.setPreferredSize(new Dimension(400, 400));

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, tableCard, detail);
        split.setResizeWeight(0.64);
        split.setBorder(null);
        split.setOpaque(false);

        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);
        panel.add(toolbar, BorderLayout.NORTH);
        panel.add(split, BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildHistoryTab() {
        JTable table = UiUtil.singleSelectTable(historyModel);
        UiUtil.useStatusPill(table, 4);
        RoundedPanel card = new RoundedPanel(new BorderLayout(), 1);
        card.add(UiUtil.scroll(table), BorderLayout.CENTER);
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(14, 0, 0, 0));
        panel.add(card, BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildCourseTab() {
        JTable table = UiUtil.singleSelectTable(courseModel);
        table.getColumnModel().getColumn(0).setMaxWidth(80);
        JButton join = Theme.primaryButton("＋ 輸入課程代碼加入課程");
        join.addActionListener(e -> doJoin());
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(10, 16, 10, 12)));
        bar.add(Theme.label("老師把你加入的課程，或你用課程代碼加入的課程，都會列在這裡",
                Font.PLAIN, 13, Theme.MUTED), BorderLayout.WEST);
        bar.add(join, BorderLayout.EAST);
        RoundedPanel card = new RoundedPanel(new BorderLayout(), 1);
        card.add(bar, BorderLayout.NORTH);
        card.add(UiUtil.scroll(table), BorderLayout.CENTER);
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(14, 0, 0, 0));
        panel.add(card, BorderLayout.CENTER);
        return panel;
    }

    // ---------- 資料載入 ----------

    /** 重新載入我修的課程（課程選單、我的課程分頁），再載入作業 */
    private void loadCoursesThenAssignments() {
        UiUtil.runAsync(this, api::listCourses, list -> {
            String keep = selectedCourseId();
            updatingFilter = true;
            myCourses = list;
            courseFilter.removeAllItems();
            courseFilter.addItem("全部課程");
            courseModel.setRowCount(0);
            for (int i = 0; i < list.size(); i++) {
                CourseView v = list.get(i);
                courseFilter.addItem(v.course.getName());
                if (v.course.getId().equals(keep)) courseFilter.setSelectedIndex(i + 1);
                courseModel.addRow(new Object[]{v.course.getId(), v.course.getName(), v.teacherName,
                        v.assignmentCount});
            }
            updatingFilter = false;
            loadAssignments();
        });
    }

    private String selectedCourseId() {
        int i = courseFilter.getSelectedIndex();
        return i <= 0 || i > myCourses.size() ? null : myCourses.get(i - 1).course.getId();
    }

    private void loadAssignments() {
        String keyword = searchField.getText();
        String courseId = selectedCourseId();
        UiUtil.runAsync(this, () -> api.listAssignments(keyword, courseId), list -> {
            views = list;
            assignmentModel.setRowCount(0);
            int todo = 0;
            int done = 0;
            int missed = 0;
            for (AssignmentView v : list) {
                Assignment a = v.assignment;
                String mine = v.mySubmission == null ? "未繳交" : v.mySubmission.getStatus().getLabel();
                assignmentModel.addRow(new Object[]{a.getId(), a.getCourseName(), a.getTitle(),
                        TimeFormat.minute(a.getDueTime()), v.status.getLabel(), mine,
                        v.myGrade == null ? "" : String.valueOf(v.myGrade.getScore())});
                if (v.mySubmission != null) done++;
                else if (v.status == AssignmentStatus.CLOSED) missed++;
                else todo++;
            }
            todoCard.setValue(String.valueOf(todo));
            doneCard.setValue(String.valueOf(done));
            closedCard.setValue(String.valueOf(missed));
            detail.show(null);
        });
    }

    private void loadHistory() {
        UiUtil.runAsync(this, api::mySubmissions, list -> {
            historyModel.setRowCount(0);
            for (Submission s : list) {
                historyModel.addRow(new Object[]{s.getAssignmentId(), s.getFileName(),
                        UiUtil.formatSize(s.getFileSize()), TimeFormat.second(s.getSubmittedAt()),
                        s.getStatus().getLabel()});
            }
        });
    }

    // ---------- 按鈕動作 ----------

    private void doJoin() {
        String code = UiUtil.askText(this, "加入課程", "請輸入老師給你的課程代碼（6 個英文字母或數字）", null);
        if (code == null) return;
        UiUtil.runAsync(this, () -> api.joinCourse(code), v -> {
            UiUtil.showInfo(this, "已加入「" + v.course.getName() + "」（授課教師：" + v.teacherName + "）");
            loadCoursesThenAssignments();
        });
    }

    private void doUpload() {
        AssignmentView v = requireSelected();
        if (v == null) return;
        File file = UiUtil.chooseOpenFile(this, "選擇要繳交的檔案");
        if (file == null) return;
        if (v.myGrade != null) {
            UiUtil.showError(this, "老師已經評分，不能再重交；如果需要修改，請老師先清除成績。");
            return;
        }
        if (v.mySubmission != null && !UiUtil.confirm(this, "你已經繳交過，要用新檔案取代舊的嗎？")) return;
        UiUtil.runAsync(this, () -> api.submit(student, v.assignment, file.toPath()), s -> {
            UiUtil.showInfo(this, "繳交成功！\n檔名：" + s.getFileName() + "\n狀態：" + s.getStatus().getLabel());
            loadAssignments();
        });
    }

    private void doWithdraw() {
        AssignmentView v = requireSelected();
        if (v == null) return;
        if (v.mySubmission == null) {
            UiUtil.showError(this, "你尚未繳交這份作業");
            return;
        }
        if (!UiUtil.confirm(this, "確定要撤回「" + v.assignment.getTitle() + "」的繳交嗎？檔案會被刪除。")) return;
        UiUtil.runAsync(this, () -> {
            api.withdraw(student, v.assignment);
            return null;
        }, x -> {
            UiUtil.showInfo(this, "已撤回繳交");
            loadAssignments();
        });
    }

    private void doDownload() {
        AssignmentView v = requireSelected();
        if (v == null) return;
        if (v.mySubmission == null) {
            UiUtil.showError(this, "你尚未繳交這份作業");
            return;
        }
        File target = UiUtil.chooseSaveFile(this, "下載到…", v.mySubmission.getFileName());
        if (target == null) return;
        UiUtil.runAsync(this, () -> {
            api.download(v.assignment.getId(), student.getId(), target.toPath());
            return null;
        }, x -> UiUtil.showInfo(this, "已下載到：" + target));
    }

    private AssignmentView selected() {
        int row = assignmentTable.getSelectedRow();
        return row < 0 || row >= views.size() ? null : views.get(row);
    }

    private AssignmentView requireSelected() {
        AssignmentView v = selected();
        if (v == null) UiUtil.showError(this, "請先在列表中選擇一份作業");
        return v;
    }

    /** 右側的作業詳細資訊卡片，包含上傳／下載／撤回按鈕 */
    private class DetailPanel extends RoundedPanel {
        private final JLabel course = Theme.label(" ", Font.BOLD, 12, Theme.PRIMARY);
        private final JLabel title = Theme.label("請從左側選擇一份作業", Font.BOLD, 18, Theme.TEXT);
        private final JLabel due = Theme.label(" ", Font.PLAIN, 13, Theme.MUTED);
        private final JLabel limit = Theme.label(" ", Font.PLAIN, 13, Theme.MUTED);
        private final JLabel status = UiUtil.badge(" ", Theme.MUTED, Theme.NEUTRAL_BG);
        private final JLabel mine = Theme.label(" ", Font.PLAIN, 13, Theme.TEXT);
        private final JLabel gradeLabel = Theme.label(" ", Font.BOLD, 14, Theme.TEXT);
        private final JTextArea description = new JTextArea();
        private final JButton upload = Theme.primaryButton("上傳／重新繳交");
        private final JButton download = Theme.secondaryButton("下載我的檔案");
        private final JButton withdraw = Theme.dangerButton("撤回繳交");

        DetailPanel() {
            super(new BorderLayout(0, 12), 22);
            setMinimumSize(new Dimension(320, 200));
            JPanel top = new JPanel();
            top.setOpaque(false);
            top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
            for (JLabel l : new JLabel[]{course, title, due, limit, mine, gradeLabel}) l.setAlignmentX(LEFT_ALIGNMENT);
            status.setAlignmentX(LEFT_ALIGNMENT);
            top.add(course);
            top.add(Box.createVerticalStrut(4));
            top.add(title);
            top.add(Box.createVerticalStrut(12));
            top.add(status);
            top.add(Box.createVerticalStrut(12));
            top.add(due);
            top.add(Box.createVerticalStrut(4));
            top.add(limit);
            top.add(Box.createVerticalStrut(4));
            top.add(mine);
            top.add(Box.createVerticalStrut(4));
            top.add(gradeLabel);
            top.add(Box.createVerticalStrut(14));
            top.add(Theme.label("作業說明", Font.BOLD, 13, Theme.TEXT));

            description.setEditable(false);
            description.setLineWrap(true);
            description.setWrapStyleWord(true);
            description.setFont(Theme.font(Font.PLAIN, 14));
            description.setForeground(Theme.TEXT);
            description.setBackground(new java.awt.Color(0xF9FAFB));
            description.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
            javax.swing.JScrollPane descScroll = UiUtil.scroll(description);
            descScroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER));

            upload.addActionListener(e -> doUpload());
            download.addActionListener(e -> doDownload());
            withdraw.addActionListener(e -> doWithdraw());
            JPanel buttons = new JPanel(new BorderLayout(0, 8));
            buttons.setOpaque(false);
            upload.setPreferredSize(new Dimension(100, 40));
            buttons.add(upload, BorderLayout.NORTH);
            JPanel second = new JPanel(new GridLayout(1, 2, 8, 0));
            second.setOpaque(false);
            second.add(download);
            second.add(withdraw);
            buttons.add(second, BorderLayout.CENTER);

            add(top, BorderLayout.NORTH);
            add(descScroll, BorderLayout.CENTER);
            add(buttons, BorderLayout.SOUTH);
            show(null);
        }

        void show(AssignmentView v) {
            boolean has = v != null;
            boolean graded = has && v.myGrade != null;
            upload.setEnabled(has && !graded);
            download.setEnabled(has && v.mySubmission != null);
            withdraw.setEnabled(has && v.mySubmission != null && !graded);
            if (!has) {
                course.setText(" ");
                title.setText(myCourses.isEmpty() ? "你還沒有加入任何課程" : "請從左側選擇一份作業");
                status.setVisible(false);
                due.setText(" ");
                limit.setText(" ");
                mine.setText(" ");
                gradeLabel.setText(" ");
                description.setText(myCourses.isEmpty()
                        ? "請按右上角的「＋ 加入課程」，輸入老師給的課程代碼；或請老師把你加入課程。" : "");
                return;
            }
            Assignment a = v.assignment;
            course.setText(a.getCourseName());
            title.setText(a.getTitle());
            status.setText(v.status.getLabel());
            java.awt.Color[] c = UiUtil.statusColors(v.status.getLabel());
            status.setForeground(c[0]);
            status.setBackground(c[1]);
            status.setVisible(true);
            due.setText("截止時間　" + TimeFormat.minute(a.getDueTime())
                    + (a.isAllowLate() ? "（可遲交）" : "（不接受遲交）"));
            limit.setText("檔案上限　" + a.getMaxSizeMb() + " MB");
            Submission s = v.mySubmission;
            mine.setText(s == null ? "我的繳交　尚未繳交"
                    : "我的繳交　" + s.getFileName() + "（" + UiUtil.formatSize(s.getFileSize()) + "，"
                    + TimeFormat.second(s.getSubmittedAt()) + "，" + s.getStatus().getLabel() + "）");
            Grade g = v.myGrade;
            if (g == null) {
                gradeLabel.setText(s == null ? " " : "成績　　老師還沒評分");
                gradeLabel.setForeground(Theme.MUTED);
                description.setText(a.getDescription());
            } else {
                gradeLabel.setText("成績　　" + g.getScore() + " 分");
                gradeLabel.setForeground(g.isPassed() ? Theme.SUCCESS : Theme.DANGER);
                // 評語放在作業說明上面，學生一眼就看得到
                description.setText((g.getComment().isEmpty() ? "" : "【老師評語】\n" + g.getComment() + "\n\n")
                        + "【作業說明】\n" + a.getDescription());
            }
            description.setCaretPosition(0);
        }
    }
}
