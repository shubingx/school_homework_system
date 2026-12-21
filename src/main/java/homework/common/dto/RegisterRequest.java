package homework.common.dto;

/** POST /api/register 的請求內容 */
public class RegisterRequest {
    public String id;
    public String name;
    public String password;
    /** 教師註冊碼：留空代表註冊學生帳號；要註冊教師必須填對伺服器設定的 TEACHER_CODE */
    public String teacherCode;

    public RegisterRequest() { }

    public RegisterRequest(String id, String name, String password, String teacherCode) {
        this.id = id;
        this.name = name;
        this.password = password;
        this.teacherCode = teacherCode;
    }
}
