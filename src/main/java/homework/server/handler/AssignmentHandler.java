package homework.server.handler;

import com.sun.net.httpserver.HttpExchange;
import homework.common.dto.AssignmentForm;
import homework.common.dto.GradeForm;
import homework.common.model.Teacher;
import homework.server.service.AssignmentService;
import homework.server.service.AuthService;
import homework.server.service.GradeService;

import java.util.Collections;
import java.util.Map;

/**
 * 作業相關 API：
 *   GET    /api/assignments?q=關鍵字&course=課程編號   作業列表（學生、教師，兩個參數都可省略）
 *   POST   /api/assignments                 新增作業（教師）
 *   PUT    /api/assignments/{id}            修改作業（教師）
 *   DELETE /api/assignments/{id}            刪除作業（教師）
 *   GET    /api/assignments/{id}/roster     繳交名單（教師）
 *   GET    /api/assignments/{id}/export     匯出繳交名單 CSV（教師）
 *   PUT    /api/assignments/{id}/grades/{學號}  評分或修改分數（教師）
 *   DELETE /api/assignments/{id}/grades/{學號}  清除成績（教師）
 */
public class AssignmentHandler extends BaseHandler {
    private final AssignmentService assignmentService;
    private final GradeService gradeService;

    public AssignmentHandler(AuthService authService, AssignmentService assignmentService,
                             GradeService gradeService) {
        super(authService);
        this.assignmentService = assignmentService;
        this.gradeService = gradeService;
    }

    @Override
    protected Object route(HttpExchange ex, String method, String[] path) throws Exception {
        // path = ["api", "assignments", {id}, {action}]
        if (path.length == 2) {
            if (method.equals("GET")) {
                Map<String, String> q = query(ex);
                return assignmentService.list(requireUser(ex), q.get("q"), q.get("course"));
            }
            if (method.equals("POST")) {
                Teacher t = requireTeacher(ex);
                return assignmentService.create(t, readJson(ex, AssignmentForm.class));
            }
        } else if (path.length == 3) {
            String id = path[2];
            if (method.equals("PUT")) {
                Teacher t = requireTeacher(ex);
                return assignmentService.update(t, id, readJson(ex, AssignmentForm.class));
            }
            if (method.equals("DELETE")) {
                assignmentService.delete(requireTeacher(ex), id);
                return Collections.singletonMap("ok", true);
            }
        } else if (path.length == 4 && method.equals("GET")) {
            String id = path[2];
            if (path[3].equals("roster")) {
                return assignmentService.roster(requireTeacher(ex), id);
            }
            if (path[3].equals("export")) {
                String csv = assignmentService.exportCsv(requireTeacher(ex), id);
                sendText(ex, 200, "text/csv; charset=utf-8", csv);
                return null;
            }
        } else if (path.length == 5 && path[3].equals("grades")) {
            String id = path[2];
            String studentId = path[4];
            if (method.equals("PUT")) {
                Teacher t = requireTeacher(ex);
                return gradeService.grade(t, id, studentId, readJson(ex, GradeForm.class));
            }
            if (method.equals("DELETE")) {
                gradeService.removeGrade(requireTeacher(ex), id, studentId);
                return Collections.singletonMap("ok", true);
            }
        }
        throw methodNotAllowed();
    }
}
