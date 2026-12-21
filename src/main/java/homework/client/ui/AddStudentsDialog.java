package homework.client.ui;

import com.formdev.flatlaf.icons.FlatSearchIcon;
import homework.common.AccountRules;
import homework.common.dto.CourseMember;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.RowFilter;
import javax.swing.SwingConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableRowSorter;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 把學生加入課程的對話框：列出系統裡所有學生帳號，老師勾選要加入的人。
 *   - 上方搜尋框可以用學號或姓名篩選
 *   - 「全選」只會勾選目前看得到、而且還沒加入的學生
 *   - 「從名單檔勾選」：選一個 .txt / .csv 名單，檔案裡的學號會自動被勾起來
 *   - 已經在課程裡的學生會顯示「已在課程中」，不能再勾
 * 按「加入」後用 getStudentIds() 取得勾選的學號；按「取消」回傳 null。
 */
public class AddStudentsDialog extends JDialog {
    private static final int COL_CHECK = 0;
    private static final int COL_ID = 1;
    private static final int COL_NAME = 2;
    private static final int COL_STATE = 3;

    private final List<CourseMember> students;
    private final DefaultTableModel model;
    private final JTable table;
    private final TableRowSorter<DefaultTableModel> sorter;
    private final JTextField searchField = new JTextField(18);
    private final JLabel countLabel = Theme.label(" ", Font.PLAIN, 13, Theme.MUTED);
    private final JButton ok = Theme.primaryButton("加入");
    private List<String> result;

    public AddStudentsDialog(JFrame owner, String courseName, List<CourseMember> students) {
        super(owner, "加入學生到「" + courseName + "」", true);
        this.students = students;

        // 第 0 欄是勾選框（Boolean），只有還沒加入的學生可以勾
        model = new DefaultTableModel(new Object[]{"選取", "學號", "姓名", "狀態"}, 0) {
            @Override
            public Class<?> getColumnClass(int column) {
                return column == COL_CHECK ? Boolean.class : String.class;
            }

            @Override
            public boolean isCellEditable(int row, int column) {
                return column == COL_CHECK && !students.get(row).enrolled;
            }
        };
        for (CourseMember m : students) {
            model.addRow(new Object[]{false, m.studentId, m.studentName, m.enrolled ? "已在課程中" : ""});
        }
        model.addTableModelListener(e -> updateCount());

        table = UiUtil.singleSelectTable(model);
        table.setDefaultRenderer(Boolean.class, new CheckRenderer());
        table.getColumnModel().getColumn(COL_CHECK).setMaxWidth(60);
        table.getColumnModel().getColumn(COL_STATE).setPreferredWidth(90);
        sorter = new TableRowSorter<>(model);
        table.setRowSorter(sorter);
        // 點這一列的任何地方都能勾選／取消，不一定要點到小方框
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int viewRow = table.rowAtPoint(e.getPoint());
                int viewCol = table.columnAtPoint(e.getPoint());
                if (viewRow < 0 || table.convertColumnIndexToModel(viewCol) == COL_CHECK) return;
                int row = table.convertRowIndexToModel(viewRow);
                if (!students.get(row).enrolled) {
                    model.setValueAt(!Boolean.TRUE.equals(model.getValueAt(row, COL_CHECK)), row, COL_CHECK);
                }
            }
        });

        searchField.putClientProperty("JTextField.placeholderText", "用學號或姓名篩選…");
        searchField.putClientProperty("JTextField.leadingIcon", new FlatSearchIcon());
        searchField.putClientProperty("JTextField.showClearButton", true);
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { applyFilter(); }
            @Override public void removeUpdate(DocumentEvent e) { applyFilter(); }
            @Override public void changedUpdate(DocumentEvent e) { applyFilter(); }
        });

        JButton selectAll = Theme.secondaryButton("全選");
        JButton selectNone = Theme.secondaryButton("全不選");
        JButton importButton = Theme.secondaryButton("從名單檔勾選…");
        selectAll.addActionListener(e -> setVisibleChecked(true));
        selectNone.addActionListener(e -> setVisibleChecked(false));
        importButton.addActionListener(e -> doImport());

        JPanel tools = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        tools.setOpaque(false);
        tools.add(searchField);
        tools.add(selectAll);
        tools.add(selectNone);
        tools.add(importButton);

        JButton cancel = Theme.secondaryButton("取消");
        cancel.addActionListener(e -> dispose());
        ok.addActionListener(e -> onOk());
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        right.setOpaque(false);
        right.add(cancel);
        right.add(ok);
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setOpaque(false);
        bottom.add(countLabel, BorderLayout.WEST);
        bottom.add(right, BorderLayout.EAST);

        RoundedPanel tableCard = new RoundedPanel(new BorderLayout(), 1);
        tableCard.add(UiUtil.scroll(table), BorderLayout.CENTER);
        tableCard.setPreferredSize(new Dimension(560, 380));

        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBackground(Theme.SURFACE);
        panel.setBorder(BorderFactory.createEmptyBorder(18, 22, 18, 22));
        panel.add(tools, BorderLayout.NORTH);
        panel.add(tableCard, BorderLayout.CENTER);
        panel.add(bottom, BorderLayout.SOUTH);

        setContentPane(panel);
        getRootPane().setDefaultButton(ok);
        updateCount();
        pack();
        setLocationRelativeTo(owner);
    }

    /** 按「加入」才有值，按「取消」回傳 null */
    public List<String> getStudentIds() {
        return result;
    }

    private List<String> checkedIds() {
        List<String> ids = new ArrayList<>();
        for (int row = 0; row < model.getRowCount(); row++) {
            CourseMember m = students.get(row);
            if (!m.enrolled && Boolean.TRUE.equals(model.getValueAt(row, COL_CHECK))) ids.add(m.studentId);
        }
        return ids;
    }

    private void updateCount() {
        int available = 0;
        for (CourseMember m : students) {
            if (!m.enrolled) available++;
        }
        int checked = checkedIds().size();
        if (students.isEmpty()) {
            countLabel.setText("系統裡還沒有學生帳號，請學生先註冊");
        } else if (available == 0) {
            countLabel.setText("所有學生都已經在這門課裡了");
        } else {
            countLabel.setText("已勾選 " + checked + " 位（可加入 " + available + " 位）");
        }
        ok.setText(checked > 0 ? "加入 " + checked + " 位" : "加入");
        ok.setEnabled(checked > 0);
    }

    private void applyFilter() {
        String k = searchField.getText().trim().toLowerCase(Locale.ROOT);
        if (k.isEmpty()) {
            sorter.setRowFilter(null);
            return;
        }
        sorter.setRowFilter(new RowFilter<DefaultTableModel, Integer>() {
            @Override
            public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> e) {
                return e.getStringValue(COL_ID).toLowerCase(Locale.ROOT).contains(k)
                        || e.getStringValue(COL_NAME).toLowerCase(Locale.ROOT).contains(k);
            }
        });
    }

    /** 勾選／取消目前畫面上看得到（符合搜尋）的學生 */
    private void setVisibleChecked(boolean checked) {
        for (int viewRow = 0; viewRow < table.getRowCount(); viewRow++) {
            int row = table.convertRowIndexToModel(viewRow);
            if (!students.get(row).enrolled) model.setValueAt(checked, row, COL_CHECK);
        }
    }

    private void onOk() {
        List<String> ids = checkedIds();
        if (ids.isEmpty()) {
            UiUtil.showError(this, "請至少勾選一位學生");
            return;
        }
        result = ids;
        dispose();
    }

    /** 讀名單檔，把裡面的學號在清單中勾起來 */
    private void doImport() {
        File file = UiUtil.chooseOpenFile(this, "選擇學生名單（.txt 或 .csv）");
        if (file == null) return;
        String text;
        try {
            text = readText(file);
        } catch (IOException e) {
            UiUtil.showError(this, "無法讀取檔案：" + e.getMessage());
            return;
        }
        List<String> ids = idsFromFile(text);
        if (ids.isEmpty()) {
            UiUtil.showError(this, "檔案裡找不到學號。請確認每一行的第一欄是學號（英文字母和數字）。");
            return;
        }
        int checked = 0;
        int already = 0;
        List<String> missing = new ArrayList<>();
        for (String id : ids) {
            int row = indexOf(id);
            if (row < 0) {
                missing.add(id);
            } else if (students.get(row).enrolled) {
                already++;
            } else {
                model.setValueAt(true, row, COL_CHECK);
                checked++;
            }
        }
        StringBuilder sb = new StringBuilder("名單裡有 " + ids.size() + " 個學號，已幫你勾選 " + checked + " 位。");
        if (already > 0) sb.append("\n有 ").append(already).append(" 位本來就在課程裡。");
        if (!missing.isEmpty()) {
            sb.append("\n\n這些學號還沒有註冊帳號，無法加入：").append(String.join("、", missing));
        }
        sb.append("\n\n確認勾選沒問題後，請按「加入」。");
        UiUtil.showInfo(this, sb.toString());
    }

    private int indexOf(String id) {
        for (int i = 0; i < students.size(); i++) {
            if (students.get(i).studentId.equals(id)) return i;
        }
        return -1;
    }

    /** 名單檔：每一行取第一欄（略過「學號」這種標題列和空白行），轉成大寫並去掉重複 */
    public static List<String> idsFromFile(String text) {
        Set<String> ids = new LinkedHashSet<>();
        for (String line : text.split("\\r?\\n")) {
            String first = line.replace("\uFEFF", "").split("[,;\\t]", 2)[0].replace("\"", "").trim();
            if (AccountRules.checkId(first) == null) ids.add(AccountRules.normalizeId(first));
        }
        return new ArrayList<>(ids);
    }

    /** Excel 在中文 Windows 存的 CSV 常是 Big5（MS950），不是 UTF-8：先試 UTF-8，不行再用 MS950 */
    private static String readText(File file) throws IOException {
        byte[] bytes = Files.readAllBytes(file.toPath());
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, Charset.forName("MS950"));
        }
    }

    /** 勾選框：已在課程中的學生顯示成打勾但灰色（不能點） */
    private class CheckRenderer extends JCheckBox implements TableCellRenderer {
        CheckRenderer() {
            setHorizontalAlignment(SwingConstants.CENTER);
            setOpaque(true);
        }

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus,
                                                       int viewRow, int column) {
            int row = t.convertRowIndexToModel(viewRow);
            boolean enrolled = students.get(row).enrolled;
            setSelected(enrolled || Boolean.TRUE.equals(value));
            setEnabled(!enrolled);
            setBackground(selected ? t.getSelectionBackground() : t.getBackground());
            return this;
        }
    }
}
