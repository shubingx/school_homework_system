package homework.client.ui;

import homework.client.api.ApiClient;
import homework.common.dto.CourseMember;
import homework.common.dto.CourseView;
import homework.common.dto.EnrollResult;
import homework.common.model.Course;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.util.ArrayList;
import java.util.List;

/**
 * 教師的「課程管理」分頁：
 *   左邊：我開的課程（建立、改名、刪除）
 *   右邊：選取課程的課程代碼（開啟／換新／關閉／複製）與學生名單（加入、匯入、移出）
 */
public class CoursePanel extends JPanel {
    private final JFrame owner;
    private final ApiClient api;
    /** 課程有變動時通知教師主畫面（更新作業頁的課程下拉選單） */
    private final Runnable onCoursesChanged;

    private final DefaultTableModel courseModel =
            UiUtil.readOnlyModel("編號", "課程名稱", "學生人數", "作業數", "課程代碼");
    private final JTable courseTable = UiUtil.singleSelectTable(courseModel);
    private final DefaultTableModel memberModel = UiUtil.readOnlyModel("學號", "姓名");
    private final JTable memberTable = UiUtil.singleSelectTable(memberModel);

    private final JLabel courseTitle = Theme.label("請從左側選擇一門課程", Font.BOLD, 16, Theme.TEXT);
    private final JLabel codeLabel = Theme.label(" ", Font.BOLD, 22, Theme.PRIMARY);
    private final JLabel codeHint = Theme.label(" ", Font.PLAIN, 12, Theme.MUTED);
    private final JButton openCode = Theme.primaryButton("開啟課程代碼");
    private final JButton closeCode = Theme.dangerButton("關閉代碼");
    private final JButton copyCode = Theme.secondaryButton("複製代碼");
    private final JButton addStudents = Theme.primaryButton("＋ 加入學生");
    private final JButton removeStudent = Theme.dangerButton("移出選取的學生");

    private List<CourseView> courses = new ArrayList<>();
    private List<CourseMember> members = new ArrayList<>();

    public CoursePanel(JFrame owner, ApiClient api, Runnable onCoursesChanged) {
        super(new BorderLayout());
        this.owner = owner;
        this.api = api;
        this.onCoursesChanged = onCoursesChanged;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(14, 0, 0, 0));

        // ----- 左：課程列表 -----
        JButton create = Theme.primaryButton("＋ 建立課程");
        JButton rename = Theme.secondaryButton("改名");
        JButton delete = Theme.dangerButton("刪除");
        create.addActionListener(e -> doCreate());
        rename.addActionListener(e -> doRename());
        delete.addActionListener(e -> doDelete());
        JPanel courseButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        courseButtons.setOpaque(false);
        courseButtons.add(rename);
        courseButtons.add(delete);
        courseButtons.add(create);
        int[] widths = {60, 220, 70, 60, 90};
        for (int i = 0; i < widths.length; i++) {
            courseTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        courseTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) showSelected();
        });
        RoundedPanel courseCard = new RoundedPanel(new BorderLayout(), 1);
        courseCard.add(titleBar(Theme.label("我開的課程", Font.BOLD, 15, Theme.TEXT), courseButtons),
                BorderLayout.NORTH);
        courseCard.add(UiUtil.scroll(courseTable), BorderLayout.CENTER);

        // ----- 右上：課程代碼 -----
        openCode.addActionListener(e -> doOpenCode());
        closeCode.addActionListener(e -> doCloseCode());
        copyCode.addActionListener(e -> doCopyCode());
        JPanel codeButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        codeButtons.setOpaque(false);
        codeButtons.add(openCode);
        codeButtons.add(copyCode);
        codeButtons.add(closeCode);
        JPanel codeBox = new JPanel(new BorderLayout(0, 6));
        codeBox.setOpaque(false);
        codeBox.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(12, 16, 14, 16)));
        JPanel codeText = new JPanel(new BorderLayout(0, 2));
        codeText.setOpaque(false);
        codeText.add(courseTitle, BorderLayout.NORTH);
        JPanel codeLine = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        codeLine.setOpaque(false);
        codeLine.add(Theme.label("課程代碼：", Font.BOLD, 14, Theme.TEXT));
        codeLine.add(codeLabel);
        codeText.add(codeLine, BorderLayout.CENTER);
        codeText.add(codeHint, BorderLayout.SOUTH);
        codeBox.add(codeText, BorderLayout.NORTH);
        codeBox.add(codeButtons, BorderLayout.SOUTH);

        // ----- 右下：學生名單 -----
        addStudents.addActionListener(e -> doAddStudents());
        removeStudent.addActionListener(e -> doRemoveStudent());
        JPanel memberButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        memberButtons.setOpaque(false);
        memberButtons.add(removeStudent);
        memberButtons.add(addStudents);
        JPanel memberPanel = new JPanel(new BorderLayout());
        memberPanel.setOpaque(false);
        memberPanel.add(titleBar(Theme.label("學生名單", Font.BOLD, 15, Theme.TEXT), memberButtons),
                BorderLayout.NORTH);
        memberPanel.add(UiUtil.scroll(memberTable), BorderLayout.CENTER);

        RoundedPanel detailCard = new RoundedPanel(new BorderLayout(), 1);
        detailCard.add(codeBox, BorderLayout.NORTH);
        detailCard.add(memberPanel, BorderLayout.CENTER);

        courseCard.setPreferredSize(new Dimension(560, 400));
        detailCard.setPreferredSize(new Dimension(520, 400));
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, courseCard, detailCard);
        split.setResizeWeight(0.5);
        split.setBorder(null);
        split.setOpaque(false);
        add(split, BorderLayout.CENTER);
        showSelected();
    }

    private static JPanel titleBar(JLabel title, JPanel right) {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(10, 16, 10, 12)));
        bar.add(title, BorderLayout.WEST);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    // ---------- 資料載入 ----------

    /** 重新載入課程列表；selectId 不是 null 時載入後選取那門課 */
    public void loadCourses(String selectId) {
        String keep = selectId != null ? selectId : selectedId();
        UiUtil.runAsync(this, api::listCourses, list -> {
            courses = list;
            courseModel.setRowCount(0);
            int selectRow = -1;
            for (int i = 0; i < list.size(); i++) {
                CourseView v = list.get(i);
                Course c = v.course;
                courseModel.addRow(new Object[]{c.getId(), c.getName(), v.studentCount, v.assignmentCount,
                        c.isJoinCodeEnabled() ? c.getJoinCode() : "未開放"});
                if (c.getId().equals(keep)) selectRow = i;
            }
            if (selectRow >= 0) courseTable.setRowSelectionInterval(selectRow, selectRow);
            showSelected();
        });
    }

    private void loadMembers(String courseId) {
        UiUtil.runAsync(this, () -> api.courseMembers(courseId), list -> {
            if (!courseId.equals(selectedId())) return; // 載入期間已經換選別的課
            members = list;
            memberModel.setRowCount(0);
            for (CourseMember m : list) {
                memberModel.addRow(new Object[]{m.studentId, m.studentName});
            }
        });
    }

    /** 依選取的課程更新右邊的代碼與名單 */
    private void showSelected() {
        CourseView v = selected();
        boolean has = v != null;
        openCode.setEnabled(has);
        addStudents.setEnabled(has);
        removeStudent.setEnabled(has);
        memberModel.setRowCount(0);
        members = new ArrayList<>();
        if (!has) {
            courseTitle.setText(courses.isEmpty() ? "還沒有課程，請先按「＋ 建立課程」" : "請從左側選擇一門課程");
            codeLabel.setText(" ");
            codeHint.setText(" ");
            closeCode.setEnabled(false);
            copyCode.setEnabled(false);
            return;
        }
        Course c = v.course;
        courseTitle.setText(c.getName() + "（" + c.getId() + "）");
        boolean open = c.isJoinCodeEnabled();
        codeLabel.setText(open ? c.getJoinCode() : "未開放");
        codeLabel.setForeground(open ? Theme.PRIMARY : Theme.MUTED);
        codeHint.setText(open ? "學生在「我的課程」輸入這組代碼就能自己加入；不想再讓人加入時請按「關閉代碼」"
                : "目前只有你能把學生加進來。開啟代碼後，學生可以輸入代碼自己加入");
        openCode.setText(open ? "換一組新代碼" : "開啟課程代碼");
        closeCode.setEnabled(open);
        copyCode.setEnabled(open);
        loadMembers(c.getId());
    }

    // ---------- 課程 ----------

    private void doCreate() {
        String name = UiUtil.askText(owner, "建立課程", "課程名稱（例如：物件導向程式設計）", null);
        if (name == null) return;
        UiUtil.runAsync(this, () -> api.createCourse(name), c -> {
            loadCourses(c.getId());
            onCoursesChanged.run();
        });
    }

    private void doRename() {
        CourseView v = requireSelected();
        if (v == null) return;
        String name = UiUtil.askText(owner, "課程改名", "新的課程名稱", v.course.getName());
        if (name == null) return;
        UiUtil.runAsync(this, () -> api.renameCourse(v.course.getId(), name), c -> {
            loadCourses(c.getId());
            onCoursesChanged.run();
        });
    }

    private void doDelete() {
        CourseView v = requireSelected();
        if (v == null) return;
        if (!UiUtil.confirm(this, "確定刪除課程「" + v.course.getName() + "」？學生名單也會一起刪除。")) return;
        UiUtil.runAsync(this, () -> {
            api.deleteCourse(v.course.getId());
            return null;
        }, x -> {
            courseTable.clearSelection();
            loadCourses(null);
            onCoursesChanged.run();
        });
    }

    // ---------- 課程代碼 ----------

    private void doOpenCode() {
        CourseView v = requireSelected();
        if (v == null) return;
        if (v.course.isJoinCodeEnabled()
                && !UiUtil.confirm(this, "換新代碼後，舊的代碼就不能用了（已加入的學生不受影響）。確定要換嗎？")) {
            return;
        }
        UiUtil.runAsync(this, () -> api.openJoinCode(v.course.getId()), c -> loadCourses(c.getId()));
    }

    private void doCloseCode() {
        CourseView v = requireSelected();
        if (v == null) return;
        UiUtil.runAsync(this, () -> api.closeJoinCode(v.course.getId()), c -> loadCourses(c.getId()));
    }

    private void doCopyCode() {
        CourseView v = requireSelected();
        if (v == null || !v.course.isJoinCodeEnabled()) return;
        Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(v.course.getJoinCode()), null);
        UiUtil.showInfo(this, "已複製課程代碼 " + v.course.getJoinCode() + "，可以貼給學生了。");
    }

    // ---------- 學生名單 ----------

    private void doAddStudents() {
        CourseView v = requireSelected();
        if (v == null) return;
        // 先跟後端拿「所有學生」清單（標出誰已在課程裡），再開勾選視窗
        UiUtil.runAsync(this, () -> api.courseCandidates(v.course.getId()), candidates -> {
            AddStudentsDialog dialog = new AddStudentsDialog(owner, v.course.getName(), candidates);
            dialog.setVisible(true);
            List<String> ids = dialog.getStudentIds();
            if (ids == null) return;
            UiUtil.runAsync(this, () -> api.addStudents(v.course.getId(), ids), r -> {
                UiUtil.showInfo(this, describe(r));
                loadCourses(v.course.getId());
                onCoursesChanged.run();
            });
        });
    }

    private void doRemoveStudent() {
        CourseView v = requireSelected();
        if (v == null) return;
        int row = memberTable.getSelectedRow();
        if (row < 0 || row >= members.size()) {
            UiUtil.showError(this, "請先在學生名單中選擇一位學生");
            return;
        }
        CourseMember m = members.get(row);
        if (!UiUtil.confirm(this, "確定把 " + m.studentName + "（" + m.studentId + "）移出「"
                + v.course.getName() + "」？\n他已繳交的檔案會保留，但之後看不到這門課的作業。")) {
            return;
        }
        UiUtil.runAsync(this, () -> {
            api.removeStudent(v.course.getId(), m.studentId);
            return null;
        }, x -> {
            loadCourses(v.course.getId());
            onCoursesChanged.run();
        });
    }

    /** 把加入結果寫成老師看得懂的一段話 */
    static String describe(EnrollResult r) {
        StringBuilder sb = new StringBuilder("已加入 " + r.added.size() + " 位學生。");
        if (!r.alreadyIn.isEmpty()) {
            sb.append("\n\n本來就在課程裡（" + r.alreadyIn.size() + " 位）：").append(String.join("、", r.alreadyIn));
        }
        if (!r.notFound.isEmpty()) {
            sb.append("\n\n找不到這些帳號，請確認學號，或請學生先註冊（" + r.notFound.size() + " 個）：")
                    .append(String.join("、", r.notFound));
        }
        if (!r.notStudent.isEmpty()) {
            sb.append("\n\n這些不是學生帳號，沒有加入：").append(String.join("、", r.notStudent));
        }
        return sb.toString();
    }

    // ---------- 選取 ----------

    private CourseView selected() {
        int row = courseTable.getSelectedRow();
        return row < 0 || row >= courses.size() ? null : courses.get(row);
    }

    private String selectedId() {
        CourseView v = selected();
        return v == null ? null : v.course.getId();
    }

    private CourseView requireSelected() {
        CourseView v = selected();
        if (v == null) UiUtil.showError(this, "請先在左邊選擇一門課程");
        return v;
    }
}
