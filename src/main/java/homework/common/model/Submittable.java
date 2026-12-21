package homework.common.model;

import homework.common.exception.SubmissionException;

/**
 * 可繳交介面（對應規格書建議的 Registerable 介面）：提供「繳交」與「撤回」的統一方法。
 * 後端的 SubmissionService 與前端的 ApiClient 都實作它，
 * 一個真的執行規則，一個透過 HTTP 呼叫後端。
 *
 * @param <F> 檔案的型別（前端是本機的 Path，後端是已上傳的檔案資訊）
 */
public interface Submittable<F> {
    Submission submit(Student student, Assignment assignment, F file) throws SubmissionException;

    void withdraw(Student student, Assignment assignment) throws SubmissionException;
}
