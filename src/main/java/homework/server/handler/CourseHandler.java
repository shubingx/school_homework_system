package homework.server.handler;

import com.sun.net.httpserver.HttpExchange;
import homework.common.dto.CourseForm;
import homework.common.dto.EnrollRequest;
import homework.common.dto.JoinRequest;
import homework.server.service.AuthService;
import homework.server.service.CourseService;

import java.util.Collections;

/**
 * 課程相關 API：
 *   GET    /api/courses                          課程列表（教師：自己開的課；學生：自己修的課）
 *   POST   /api/courses                          建立課程（教師）
 *   PUT    /api/courses/{id}                     課程改名（教師）
 *   DELETE /api/courses/{id}                     刪除課程（教師，課程裡要沒有作業）
 *   GET    /api/courses/{id}/students            選課名單（教師）
 *   GET    /api/courses/{id}/candidates          所有學生帳號，標出誰已在課程裡（教師勾選加入用）
 *   POST   /api/courses/{id}/students            加入學生，可一次匯入多個學號（教師）
 *   DELETE /api/courses/{id}/students/{學號}      把學生移出課程（教師）
 *   POST   /api/courses/{id}/join-code           開啟／換新課程代碼（教師）
 *   DELETE /api/courses/{id}/join-code           關閉課程代碼（教師）
 *   POST   /api/courses/join                     輸入課程代碼加入課程（學生）
 */
public class CourseHandler extends BaseHandler {
    private final CourseService courseService;

    public CourseHandler(AuthService authService, CourseService courseService) {
        super(authService);
        this.courseService = courseService;
    }

    @Override
    protected Object route(HttpExchange ex, String method, String[] path) throws Exception {
        // path = ["api", "courses", {id}, {action}, {學號}]
        if (path.length == 2) {
            if (method.equals("GET")) return courseService.list(requireUser(ex));
            if (method.equals("POST")) {
                return courseService.create(requireTeacher(ex), readJson(ex, CourseForm.class));
            }
        } else if (path.length == 3) {
            String id = path[2];
            if (method.equals("POST") && id.equals("join")) {
                return courseService.join(requireStudent(ex), readJson(ex, JoinRequest.class).code);
            }
            if (method.equals("PUT")) {
                return courseService.rename(requireTeacher(ex), id, readJson(ex, CourseForm.class));
            }
            if (method.equals("DELETE")) {
                courseService.delete(requireTeacher(ex), id);
                return Collections.singletonMap("ok", true);
            }
        } else if (path.length == 4) {
            String id = path[2];
            if (path[3].equals("students")) {
                if (method.equals("GET")) return courseService.members(requireTeacher(ex), id);
                if (method.equals("POST")) {
                    return courseService.addStudents(requireTeacher(ex), id,
                            readJson(ex, EnrollRequest.class).studentIds);
                }
            }
            if (path[3].equals("candidates") && method.equals("GET")) {
                return courseService.candidates(requireTeacher(ex), id);
            }
            if (path[3].equals("join-code")) {
                if (method.equals("POST")) return courseService.openJoinCode(requireTeacher(ex), id);
                if (method.equals("DELETE")) return courseService.closeJoinCode(requireTeacher(ex), id);
            }
        } else if (path.length == 5 && path[3].equals("students") && method.equals("DELETE")) {
            courseService.removeStudent(requireTeacher(ex), path[2], path[4]);
            return Collections.singletonMap("ok", true);
        }
        throw methodNotAllowed();
    }
}
