# Java 課程對照

本專案同時是 Java 期末專案。題目由「校園活動管理系統」改為「校園作業繳交系統」，並依雲端運算課（E3、F1、G4）設計成可部署到 AWS 的前後端分離架構。

系統怎麼用、怎麼部署請看根目錄的 [README.md](../README.md)；這份只整理和 Java 課評分有關的對照。

## 對應 Java 課評分項目

| 評分項目 | 在哪裡 |
|---|---|
| 類別設計、封裝 | `common/model`：欄位 private + getter；每個套件職責分明 |
| 繼承與多型 | `User` → `Student` / `Teacher`，`displayMenu()` 各自開啟不同視窗；`BaseHandler` → 各 Handler；`SubmissionException` → 6 種例外 |
| 介面設計 | `FileStorage`（本機／S3 兩種實作）、`Submittable<F>`（後端 `SubmissionService` 與前端 `ApiClient` 都實作）、`MenuHost` |
| Collections | `DataSet` 的 `LinkedHashMap`、`ArrayList` 排序、`Comparable<Assignment>` 依截止時間排序 |
| 檔案 I/O | `CsvRepository`（BufferedReader / PrintWriter，先寫暫存檔再取代，避免當機損毀資料） |
| 例外處理 | 自訂例外在後端轉成 HTTP 狀態碼，前端再還原成同一種例外並顯示訊息 |
| GUI | Swing，所有網路操作在背景執行緒（`SwingWorker`），上傳時畫面不會卡住 |
| 進階功能 | 帳號＋密碼登入、關鍵字搜尋、匯出 CSV、作業狀態（開放／已截止／可遲交）、評分與評語 |

## 物件導向設計的驗證

`src/test/java/homework/OopModelTest.java` 不啟動伺服器，直接驗證上表的物件導向設計：工廠方法、多型、介面、例外階層、排序。執行 `mvn test` 即可看到結果。

## 示範資料

第一次啟動後端時會自動建立一份「作業一：Java 物件導向練習」（7 天後截止），以及教師 `T001`、學生 `S001`～`S003`（密碼都是 `1234`），方便課堂展示。
