package homework.common.dto;

/** 後端發生錯誤時回傳的內容；type 是例外類別名稱，前端據此重建相同的例外 */
public class ErrorResponse {
    public String type;
    public String message;

    public ErrorResponse() { }

    public ErrorResponse(String type, String message) {
        this.type = type;
        this.message = message;
    }
}
