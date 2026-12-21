package homework.server.handler;

import com.sun.net.httpserver.HttpExchange;
import homework.common.dto.ConfirmRequest;
import homework.common.dto.UploadUrlRequest;
import homework.common.model.Assignment;
import homework.common.model.Student;
import homework.server.service.AuthService;
import homework.server.service.SubmissionService;

import java.util.Collections;
import java.util.Map;

/**
 * 繳交相關 API：
 *   POST   /api/submissions/upload-url               申請上傳網址（學生）
 *   POST   /api/submissions/confirm                  上傳完成，登記繳交（學生）
 *   GET    /api/submissions/mine                     我的繳交紀錄（學生）
 *   DELETE /api/submissions/{作業ID}                  撤回繳交（學生）
 *   GET    /api/submissions/{作業ID}/{學號}/download  取得下載網址（本人或該作業的教師）
 */
public class SubmissionHandler extends BaseHandler {
    private final SubmissionService submissionService;

    public SubmissionHandler(AuthService authService, SubmissionService submissionService) {
        super(authService);
        this.submissionService = submissionService;
    }

    @Override
    protected Object route(HttpExchange ex, String method, String[] path) throws Exception {
        // path = ["api", "submissions", ...]
        if (path.length == 3) {
            String action = path[2];
            if (method.equals("POST") && action.equals("upload-url")) {
                Student s = requireStudent(ex);
                return submissionService.requestUpload(s, readJson(ex, UploadUrlRequest.class));
            }
            if (method.equals("POST") && action.equals("confirm")) {
                Student s = requireStudent(ex);
                return submissionService.confirm(s, readJson(ex, ConfirmRequest.class).ticket);
            }
            if (method.equals("GET") && action.equals("mine")) {
                return submissionService.mySubmissions(requireStudent(ex));
            }
            if (method.equals("DELETE")) {
                Student s = requireStudent(ex);
                submissionService.withdraw(s, assignmentRef(action));
                Map<String, Boolean> ok = Collections.singletonMap("ok", true);
                return ok;
            }
        } else if (path.length == 5 && method.equals("GET") && path[4].equals("download")) {
            return submissionService.downloadUrl(requireUser(ex), path[2], path[3]);
        }
        throw methodNotAllowed();
    }

    /** 只帶編號的作業參考，service 會再從資料檔讀出完整資料 */
    private static Assignment assignmentRef(String id) {
        return new Assignment(id, "", "", "", null, 0, false, "");
    }
}
