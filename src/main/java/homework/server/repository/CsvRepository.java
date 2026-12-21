package homework.server.repository;

import homework.common.TimeFormat;
import homework.common.exception.StorageException;
import homework.common.exception.SubmissionException;
import homework.common.model.Assignment;
import homework.common.model.Course;
import homework.common.model.Grade;
import homework.common.model.Role;
import homework.common.model.Submission;
import homework.common.model.SubmissionStatus;
import homework.common.model.User;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 用 CSV 檔儲存使用者、課程、選課名單、作業、繳交紀錄、成績（BufferedReader / PrintWriter）。
 *
 * 為什麼每次都重新讀檔？之後部署到 AWS 時，會有好幾台 EC2 同時讀寫 EFS 上的同一份 CSV，
 * 如果各自把資料快取在記憶體，資料就會不一致。所以每次操作都：
 *   上鎖 → 讀檔 → 修改 → 寫回 → 解鎖
 * 鎖分兩層：ReentrantLock 擋同一台機器的多執行緒，FileLock 擋不同機器（EFS 支援檔案鎖）。
 */
public class CsvRepository {
    private final Path usersFile;
    private final Path coursesFile;
    private final Path enrollmentsFile;
    private final Path assignmentsFile;
    private final Path submissionsFile;
    private final Path gradesFile;
    private final Path lockFile;
    private final ReentrantLock localLock = new ReentrantLock();

    /** 交易內要做的事 */
    public interface Work<T> {
        T run(DataSet data) throws SubmissionException;
    }

    public CsvRepository(Path dataDir) throws IOException {
        Files.createDirectories(dataDir);
        this.usersFile = dataDir.resolve("users.csv");
        this.coursesFile = dataDir.resolve("courses.csv");
        this.enrollmentsFile = dataDir.resolve("enrollments.csv");
        this.assignmentsFile = dataDir.resolve("assignments.csv");
        this.submissionsFile = dataDir.resolve("submissions.csv");
        this.gradesFile = dataDir.resolve("grades.csv");
        this.lockFile = dataDir.resolve(".lock");
    }

    /** 在鎖的保護下讀取所有資料、執行 work，並寫回有變動的檔案 */
    public <T> T transaction(Work<T> work) throws SubmissionException {
        localLock.lock();
        try (FileChannel channel = FileChannel.open(lockFile,
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             FileLock ignored = channel.lock()) {
            DataSet data = load();
            T result = work.run(data);
            save(data);
            return result;
        } catch (IOException e) {
            throw new StorageException("資料檔讀寫失敗：" + e.getMessage(), e);
        } finally {
            localLock.unlock();
        }
    }

    private DataSet load() throws IOException, StorageException {
        DataSet data = new DataSet();
        readEach(usersFile, f -> {
            // id,name,role,passwordHash,sessionVersion（舊版資料沒有第 5 欄，當作 0）
            User u = User.create(f.get(0), f.get(1), Role.valueOf(f.get(2)), f.get(3));
            if (f.size() > 4 && !f.get(4).isEmpty()) u.setSessionVersion(Integer.parseInt(f.get(4)));
            data.users.put(u.getId(), u);
        });
        readEach(coursesFile, f -> {
            // id,name,teacherId,joinCode
            Course c = new Course(f.get(0), f.get(1), f.get(2), f.size() > 3 ? f.get(3) : "");
            data.courses.put(c.getId(), c);
        });
        readEach(enrollmentsFile, f -> {
            // courseId,studentId
            data.enrollments.add(DataSet.enrollKey(f.get(0), f.get(1)));
        });
        readEach(assignmentsFile, f -> {
            // id,title,courseId,description,dueTime,maxSizeMb,allowLate,teacherId
            // （舊版第 3 欄存的是課程「名稱」，伺服器啟動時會自動轉成課程編號，見 ServerApp）
            Assignment a = new Assignment(f.get(0), f.get(1), f.get(2), f.get(3),
                    LocalDateTime.parse(f.get(4), TimeFormat.MINUTE),
                    Integer.parseInt(f.get(5)), Boolean.parseBoolean(f.get(6)), f.get(7));
            Course c = data.courses.get(a.getCourseId());
            if (c != null) a.setCourseName(c.getName());
            data.assignments.put(a.getId(), a);
        });
        readEach(submissionsFile, f -> {
            // assignmentId,studentId,fileName,storageKey,fileSize,submittedAt,status
            Submission s = new Submission(f.get(0), f.get(1), f.get(2), f.get(3),
                    Long.parseLong(f.get(4)), LocalDateTime.parse(f.get(5), TimeFormat.SECOND),
                    SubmissionStatus.valueOf(f.get(6)));
            data.submissions.put(s.key(), s);
        });
        readEach(gradesFile, f -> {
            // assignmentId,studentId,score,comment,gradedAt
            Grade g = new Grade(f.get(0), f.get(1), Integer.parseInt(f.get(2)), f.get(3),
                    LocalDateTime.parse(f.get(4), TimeFormat.SECOND));
            data.grades.put(g.key(), g);
        });
        return data;
    }

    private void save(DataSet data) throws IOException {
        if (data.usersChanged) {
            List<String> lines = new ArrayList<>();
            lines.add("id,name,role,passwordHash,sessionVersion");
            for (User u : data.users.values()) {
                lines.add(CsvUtil.join(u.getId(), u.getName(), u.getRole().name(), u.getPasswordHash(),
                        String.valueOf(u.getSessionVersion())));
            }
            writeLines(usersFile, lines);
        }
        if (data.coursesChanged) {
            List<String> lines = new ArrayList<>();
            lines.add("id,name,teacherId,joinCode");
            for (Course c : data.courses.values()) {
                lines.add(CsvUtil.join(c.getId(), c.getName(), c.getTeacherId(),
                        c.getJoinCode() == null ? "" : c.getJoinCode()));
            }
            writeLines(coursesFile, lines);
        }
        if (data.enrollmentsChanged) {
            List<String> lines = new ArrayList<>();
            lines.add("courseId,studentId");
            for (String e : data.enrollments) {
                int i = e.indexOf('|');
                lines.add(CsvUtil.join(e.substring(0, i), e.substring(i + 1)));
            }
            writeLines(enrollmentsFile, lines);
        }
        if (data.assignmentsChanged) {
            List<String> lines = new ArrayList<>();
            lines.add("id,title,courseId,description,dueTime,maxSizeMb,allowLate,teacherId");
            for (Assignment a : data.assignments.values()) {
                lines.add(CsvUtil.join(a.getId(), a.getTitle(), a.getCourseId(), a.getDescription(),
                        TimeFormat.minute(a.getDueTime()), String.valueOf(a.getMaxSizeMb()),
                        String.valueOf(a.isAllowLate()), a.getTeacherId()));
            }
            writeLines(assignmentsFile, lines);
        }
        if (data.submissionsChanged) {
            List<String> lines = new ArrayList<>();
            lines.add("assignmentId,studentId,fileName,storageKey,fileSize,submittedAt,status");
            for (Submission s : data.submissions.values()) {
                lines.add(CsvUtil.join(s.getAssignmentId(), s.getStudentId(), s.getFileName(),
                        s.getStorageKey(), String.valueOf(s.getFileSize()),
                        TimeFormat.second(s.getSubmittedAt()), s.getStatus().name()));
            }
            writeLines(submissionsFile, lines);
        }
        if (data.gradesChanged) {
            List<String> lines = new ArrayList<>();
            lines.add("assignmentId,studentId,score,comment,gradedAt");
            for (Grade g : data.grades.values()) {
                lines.add(CsvUtil.join(g.getAssignmentId(), g.getStudentId(), String.valueOf(g.getScore()),
                        g.getComment(), TimeFormat.second(g.getGradedAt())));
            }
            writeLines(gradesFile, lines);
        }
    }

    /** 處理 CSV 裡的一筆紀錄 */
    private interface RowHandler {
        void accept(List<String> fields);
    }

    /**
     * 讀取 CSV（略過標題列），支援欄位內含換行，每讀到一筆紀錄就交給 handler 處理。
     * 如果某一行格式壞掉（例如用 Excel 手動改過、少了欄位、日期打錯），
     * 丟出 StorageException 並指出是哪個檔案第幾行，而不是讓伺服器每個請求都莫名其妙出錯。
     */
    private void readEach(Path file, RowHandler handler) throws IOException, StorageException {
        if (!Files.exists(file)) return;
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line = reader.readLine(); // 標題列
            int lineNo = 1;
            int startLine = 0;
            StringBuilder pending = new StringBuilder();
            while ((line = reader.readLine()) != null) {
                lineNo++;
                if (pending.length() == 0) startLine = lineNo;
                else pending.append('\n');
                pending.append(line);
                List<String> fields = CsvUtil.parse(pending.toString());
                if (fields == null) continue; // 引號未關閉，繼續讀下一行
                pending.setLength(0);
                if (fields.size() == 1 && fields.get(0).isEmpty()) continue; // 空白行
                try {
                    handler.accept(fields);
                } catch (RuntimeException e) {
                    throw new StorageException("資料檔 " + file.getFileName() + " 第 " + startLine
                            + " 行格式錯誤（" + e.getClass().getSimpleName() + "：" + e.getMessage()
                            + "），請修正或還原備份後再啟動", e);
                }
            }
            if (pending.length() > 0) {
                throw new StorageException("資料檔 " + file.getFileName() + " 第 " + startLine
                        + " 行的引號沒有關閉，請修正或還原備份後再啟動", null);
            }
        }
    }

    /** 先寫到暫存檔再取代，避免寫到一半當機造成資料損毀 */
    private void writeLines(Path file, List<String> lines) throws IOException {
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try (PrintWriter writer = new PrintWriter(Files.newBufferedWriter(tmp, StandardCharsets.UTF_8))) {
            for (String l : lines) {
                writer.println(l);
            }
        }
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
