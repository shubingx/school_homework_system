package homework.client.ui;

import com.formdev.flatlaf.icons.FlatSearchIcon;
import homework.client.api.ApiClient;
import homework.common.TimeFormat;
import homework.common.dto.AssignmentForm;
import homework.common.dto.AssignmentView;
import homework.common.dto.CourseView;
import homework.common.dto.RosterEntry;
import homework.common.model.Assignment;
import homework.common.model.AssignmentStatus;
import homework.common.model.Course;
import homework.common.model.Grade;
import homework.common.model.Submission;
import homework.common.model.Teacher;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.FlowLayout;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 教師主畫面，分成兩個分頁：
 *   作業管理：依課程發布作業（新增、修改、刪除）、查看繳交名單、評分、下載檔案、匯出 CSV
 *   課程管理：建立課程、管理學生名單、開啟／關閉課程代碼（見 CoursePanel）
 */
public class TeacherFrame extends JFrame {
    private final ApiClient api;
    private final Teacher teacher;

    private final JTextField searchField = new JTextField(18);
    /** 作業頁上方的課程篩選：第 0 項是「全部課程」，其餘對應 myCourses */
    private final JComboBox<String> courseFilter = UiUtil.safeCombo(new JComboBox<>());
    private List<Course> myCourses = new ArrayList<>();
    private boolean updatingFilter;
    private CoursePanel coursePanel;
    private final StatCard countCard = new StatCard("作業總數", Theme.PRIMARY);
    private final StatCard openCard = new StatCard("開放繳交中", Theme.SUCCESS);
    private final StatCard submittedCard = new StatCard("累計繳交份數", Theme.ACCENT);
    private final DefaultTableModel assignmentModel =
            UiUtil.readOnlyModel("編號", "課程", "標題", "截止時間", "狀態", "大小上限", "已繳交／修課人數", "已評分");
    private final JTable assignmentTable = UiUtil.singleSelectTable(assignmentModel);
    private final DefaultTableModel rosterModel =
            UiUtil.readOnlyModel("學號", "姓名", "狀態", "檔名", "大小", "繳交時間", "分數");
    private final JTable rosterTable = UiUtil.singleSelectTable(rosterModel);
    private final JLabel rosterTitle = Theme.label("繳交名單：請先選擇作業", Font.BOLD, 15, Theme.TEXT);
    private List<AssignmentView> views = new ArrayList<>();
    private List<RosterEntry> roster = new ArrayList<>();

    public TeacherFrame(ApiClient api, Teacher teacher, String serverUrl) {
        super("校園作業繳交系統 - 教師：" + teacher);
        this.api = api;
        this.teacher = teacher;
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1200, 800);
        setMinimumSize(new Dimension(1000, 660));
        setLocationRelativeTo(null);

        // 統計卡片
        JPanel stats = new JPanel(new GridLayout(1, 3, 16, 0));
        stats.setOpaque(false);
        stats.add(countCard);
        stats.add(openCard);
        stats.add(submittedCard);

        // 工具列：搜尋 + 作業管理按鈕
        searchField.putClientProperty("JTextField.placeholderText", "搜尋標題、課程或說明…");
        searchField.putClientProperty("JTextField.leadingIcon", new FlatSearchIcon());
        searchField.putClientProperty("JTextField.showClearButton", true);
        searchField.addActionListener(e -> loadAssignments());
        courseFilter.addActionListener(e -> {
            if (!updatingFilter) loadAssignments();
        });
        JButton searchButton = Theme.secondaryButton("搜尋");
        searchButton.addActionListener(e -> loadAssignments());
        JButton add = Theme.primaryButton("＋ 新增作業");
        JButton edit = Theme.secondaryButton("修改");
        JButton delete = Theme.dangerButton("刪除");
        JButton refresh = Theme.secondaryButton("重新整理");
        add.addActionListener(e -> doAdd());
        edit.addActionListener(e -> doEdit());
        delete.addActionListener(e -> doDelete());
        refresh.addActionListener(e -> loadCoursesThenAssignments());
        JPanel leftTools = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        leftTools.setOpaque(false);
        leftTools.add(Theme.label("課程", Font.BOLD, 13, Theme.TEXT));
        leftTools.add(courseFilter);
        leftTools.add(searchField);
        leftTools.add(searchButton);
        JPanel rightTools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightTools.setOpaque(false);
        rightTools.add(refresh);
        rightTools.add(edit);
        rightTools.add(delete);
        rightTools.add(add);
        JPanel toolbar = new JPanel(new BorderLayout());
        toolbar.setOpaque(false);
        toolbar.setBorder(BorderFactory.createEmptyBorder(0, 0, 12, 0));
        toolbar.add(leftTools, BorderLayout.WEST);
        toolbar.add(rightTools, BorderLayout.EAST);

        // 作業列表卡片
        UiUtil.useStatusPill(assignmentTable, 4);
        assignmentTable.getColumnModel().getColumn(0).setMaxWidth(80);
        assignmentTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) loadRoster();
        });
        RoundedPanel assignmentCard = new RoundedPanel(new BorderLayout(), 1);
        assignmentCard.add(cardTitle("我的作業", null), BorderLayout.NORTH);
        assignmentCard.add(UiUtil.scroll(assignmentTable), BorderLayout.CENTER);
        JPanel assignmentPanel = new JPanel(new BorderLayout());
        assignmentPanel.setOpaque(false);
        assignmentPanel.add(toolbar, BorderLayout.NORTH);
        assignmentPanel.add(assignmentCard, BorderLayout.CENTER);

        // 繳交名單卡片
        JButton gradeButton = Theme.secondaryButton("評分");
        gradeButton.addActionListener(e -> doGrade());
        JButton download = Theme.secondaryButton("下載選取學生的檔案");
        JButton export = Theme.primaryButton("匯出名單 CSV");
        download.addActionListener(e -> doDownload());
        export.addActionListener(e -> doExport());
        JPanel rosterButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rosterButtons.setOpaque(false);
        rosterButtons.add(gradeButton);
        rosterButtons.add(download);
        rosterButtons.add(export);
        UiUtil.useStatusPill(rosterTable, 2);
        rosterTable.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) doGrade(); // 在名單上連點兩下也可以評分
            }
        });
        RoundedPanel rosterCard = new RoundedPanel(new BorderLayout(), 1);
        rosterCard.add(cardTitle(null, rosterButtons), BorderLayout.NORTH);
        rosterCard.add(UiUtil.scroll(rosterTable), BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, assignmentPanel, rosterCard);
        split.setResizeWeight(0.5);
        split.setBorder(null);
        split.setOpaque(false);

        JPanel assignmentTab = new JPanel(new BorderLayout(0, 16));
        assignmentTab.setOpaque(false);
        assignmentTab.setBorder(BorderFactory.createEmptyBorder(14, 0, 0, 0));
        assignmentTab.add(stats, BorderLayout.NORTH);
        assignmentTab.add(split, BorderLayout.CENTER);

        // 課程有變動（新增、改名、加學生…）時，作業頁的課程選單和人數也要跟著更新
        coursePanel = new CoursePanel(this, api, this::loadCoursesThenAssignments);
        JTabbedPane tabs = new JTabbedPane();
        tabs.putClientProperty("FlatLaf.style", "tabType: underlined; font: bold");
        tabs.addTab("作業管理", assignmentTab);
        tabs.addTab("課程管理", coursePanel);

        JPanel body = new JPanel(new BorderLayout());
        body.setBackground(Theme.BACKGROUND);
        body.setBorder(BorderFactory.createEmptyBorder(16, 24, 20, 24));
        body.add(tabs, BorderLayout.CENTER);

        setLayout(new BorderLayout());
        add(new AppHeader(this, api, teacher, serverUrl, "教師管理後台"), BorderLayout.NORTH);
        add(body, BorderLayout.CENTER);
        coursePanel.loadCourses(null);
        loadCoursesThenAssignments();
    }

    /** 卡片上方的標題列；title 為 null 時使用 rosterTitle（會隨選取的作業改變） */
    private JPanel cardTitle(String title, JPanel right) {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(12, 16, 12, 12)));
        JLabel l = title == null ? rosterTitle : Theme.label(title, Font.BOLD, 15, Theme.TEXT);
        bar.add(l, BorderLayout.WEST);
        if (right != null) bar.add(right, BorderLayout.EAST);
        return bar;
    }

    // ---------- 資料載入 ----------

    /** 重新載入我的課程（更新課程下拉選單），再載入作業 */
    private void loadCoursesThenAssignments() {
        UiUtil.runAsync(this, api::listCourses, list -> {
            String keep = selectedCourseId();
            updatingFilter = true; // 改選單內容時不要每改一項就重載一次作業
            myCourses = new ArrayList<>();
            courseFilter.removeAllItems();
            courseFilter.addItem("全部課程");
            for (CourseView v : list) {
                myCourses.add(v.course);
                courseFilter.addItem(v.course.getName());
                if (v.course.getId().equals(keep)) courseFilter.setSelectedIndex(myCourses.size());
            }
            updatingFilter = false;
            loadAssignments();
        });
    }

    /** 課程選單目前選的課程編號；選「全部課程」時是 null */
    private String selectedCourseId() {
        int i = courseFilter.getSelectedIndex();
        return i <= 0 || i > myCourses.size() ? null : myCourses.get(i - 1).getId();
    }

    private void loadAssignments() {
        String keyword = searchField.getText();
        String courseId = selectedCourseId();
        UiUtil.runAsync(this, () -> api.listAssignments(keyword, courseId), list -> {
            views = list;
            assignmentModel.setRowCount(0);
            int open = 0;
            int submitted = 0;
            for (AssignmentView v : list) {
                Assignment a = v.assignment;
                assignmentModel.addRow(new Object[]{a.getId(), a.getCourseName(), a.getTitle(),
                        TimeFormat.minute(a.getDueTime()), v.status.getLabel(), a.getMaxSizeMb() + " MB",
                        v.submittedCount + " / " + v.studentCount, v.gradedCount + " / " + v.submittedCount});
                if (v.status == AssignmentStatus.OPEN) open++;
                submitted += v.submittedCount;
            }
            countCard.setValue(String.valueOf(list.size()));
            openCard.setValue(String.valueOf(open));
            submittedCard.setValue(String.valueOf(submitted));
            rosterModel.setRowCount(0);
            roster = new ArrayList<>();
            rosterTitle.setText("繳交名單：請先選擇作業");
        });
    }

    private void loadRoster() {
        AssignmentView v = selected();
        if (v == null) return;
        UiUtil.runAsync(this, () -> api.roster(v.assignment.getId()), list -> {
            roster = list;
            rosterModel.setRowCount(0);
            for (RosterEntry e : list) {
                Submission s = e.submission;
                if (s == null) {
                    rosterModel.addRow(new Object[]{e.studentId, e.studentName, "未繳交", "", "", "", ""});
                } else {
                    rosterModel.addRow(new Object[]{e.studentId, e.studentName, s.getStatus().getLabel(),
                            s.getFileName(), UiUtil.formatSize(s.getFileSize()), TimeFormat.second(s.getSubmittedAt()),
                            e.grade == null ? "未評分" : String.valueOf(e.grade.getScore())});
                }
            }
            rosterTitle.setText("繳交名單：" + v.assignment.getTitle());
        });
    }

    // ---------- 按鈕動作 ----------

    private void doAdd() {
        if (myCourses.isEmpty()) {
            UiUtil.showError(this, "作業要發布在課程底下。請先到「課程管理」分頁建立課程，並把學生加進去。");
            return;
        }
        AssignmentDialog dialog = new AssignmentDialog(this, null, myCourses, selectedCourseId());
        dialog.setVisible(true);
        AssignmentForm form = dialog.getForm();
        if (form == null) return;
        UiUtil.runAsync(this, () -> api.createAssignment(form), a -> {
            UiUtil.showInfo(this, "已在「" + a.getCourseName() + "」新增作業 " + a.getId());
            loadAssignments();
            coursePanel.loadCourses(null); // 更新課程的作業數
        });
    }

    private void doEdit() {
        AssignmentView v = requireSelected();
        if (v == null) return;
        AssignmentDialog dialog = new AssignmentDialog(this, v.assignment, myCourses, null);
        dialog.setVisible(true);
        AssignmentForm form = dialog.getForm();
        if (form == null) return;
        UiUtil.runAsync(this, () -> api.updateAssignment(v.assignment.getId(), form), a -> {
            UiUtil.showInfo(this, "已更新作業 " + a.getId());
            loadAssignments();
        });
    }

    private void doDelete() {
        AssignmentView v = requireSelected();
        if (v == null) return;
        if (!UiUtil.confirm(this, "確定刪除「" + v.assignment.getTitle() + "」？所有學生的繳交檔案也會一併刪除。")) {
            return;
        }
        UiUtil.runAsync(this, () -> {
            api.deleteAssignment(v.assignment.getId());
            return null;
        }, x -> {
            loadAssignments();
            coursePanel.loadCourses(null);
        });
    }

    private void doDownload() {
        AssignmentView v = requireSelected();
        if (v == null) return;
        int row = rosterTable.getSelectedRow();
        if (row < 0 || row >= roster.size() || roster.get(row).submission == null) {
            UiUtil.showError(this, "請在繳交名單中選擇一位已繳交的學生");
            return;
        }
        RosterEntry e = roster.get(row);
        File target = UiUtil.chooseSaveFile(this, "下載到…", e.studentId + "_" + e.submission.getFileName());
        if (target == null) return;
        UiUtil.runAsync(this, () -> {
            api.download(v.assignment.getId(), e.studentId, target.toPath());
            return null;
        }, x -> UiUtil.showInfo(this, "已下載到：" + target));
    }

    /** 幫名單上選取的學生評分、改分數或清除成績 */
    private void doGrade() {
        AssignmentView v = requireSelected();
        if (v == null) return;
        int row = rosterTable.getSelectedRow();
        if (row < 0 || row >= roster.size() || roster.get(row).submission == null) {
            UiUtil.showError(this, "請在繳交名單中選擇一位已繳交的學生");
            return;
        }
        RosterEntry e = roster.get(row);
        GradeDialog dialog = new GradeDialog(this, e.studentName + "（" + e.studentId + "）",
                e.submission.getFileName(), e.grade);
        dialog.setVisible(true);
        String aid = v.assignment.getId();
        if (dialog.getResult() == GradeDialog.Result.SAVE) {
            int score = dialog.getScore();
            String comment = dialog.getComment();
            UiUtil.runAsync(this, () -> api.grade(aid, e.studentId, score, comment), g -> refreshAfterGrade(row));
        } else if (dialog.getResult() == GradeDialog.Result.CLEAR) {
            UiUtil.runAsync(this, () -> {
                api.removeGrade(aid, e.studentId);
                return null;
            }, x -> refreshAfterGrade(row));
        }
    }

    /** 評分後只更新名單和作業列表的「已評分」數字，選取的作業與學生保持不變 */
    private void refreshAfterGrade(int rosterRow) {
        int assignmentRow = assignmentTable.getSelectedRow();
        AssignmentView v = selected();
        if (v == null) return;
        UiUtil.runAsync(this, () -> api.roster(v.assignment.getId()), list -> {
            roster = list;
            int graded = 0;
            for (int i = 0; i < list.size() && i < rosterModel.getRowCount(); i++) {
                Grade g = list.get(i).grade;
                rosterModel.setValueAt(list.get(i).submission == null ? "" : (g == null ? "未評分"
                        : String.valueOf(g.getScore())), i, 6);
                if (g != null) graded++;
            }
            if (assignmentRow >= 0) {
                v.gradedCount = graded;
                assignmentModel.setValueAt(graded + " / " + v.submittedCount, assignmentRow, 7);
            }
            if (rosterRow < rosterTable.getRowCount()) rosterTable.setRowSelectionInterval(rosterRow, rosterRow);
        });
    }

    private void doExport() {
        AssignmentView v = requireSelected();
        if (v == null) return;
        File target = UiUtil.chooseSaveFile(this, "匯出繳交名單", v.assignment.getId() + "_繳交名單.csv");
        if (target == null) return;
        UiUtil.runAsync(this, () -> {
            api.exportCsv(v.assignment.getId(), target.toPath());
            return null;
        }, x -> UiUtil.showInfo(this, "已匯出到：" + target));
    }

    private AssignmentView selected() {
        int row = assignmentTable.getSelectedRow();
        return row < 0 || row >= views.size() ? null : views.get(row);
    }

    private AssignmentView requireSelected() {
        AssignmentView v = selected();
        if (v == null) UiUtil.showError(this, "請先在作業列表中選擇一份作業");
        return v;
    }
}
