# 校園作業繳交系統（作業一）

Java 期末專案，題目由「校園活動管理系統」改為「校園作業繳交系統」，並依雲端運算課（E3、F1、G4）設計成可部署到 AWS 的前後端分離架構。

- **前端**：Swing 桌面程式（學生端、教師端）
- **後端**：JDK 內建 `com.sun.net.httpserver.HttpServer`，不需要 Spring
- **資料**：使用者、作業、繳交紀錄存 CSV（`BufferedReader` / `PrintWriter`）
- **附件**：預設存到 AWS S3；沒有 AWS 時可切換成本機資料夾（開發模式）
- Java 11 以上，Maven 專案，依賴只有 Gson、AWS SDK（S3）與 FlatLaf（介面外觀）

完整的功能與架構說明請看 [系統說明.md](系統說明.md)。

> **組員請先看 [組員操作手冊.md](組員操作手冊.md)**：從下載、安裝、打包到在 AWS 跑測試、要交哪些截圖，一步一步照做。

## 一、快速開始

需要先安裝 JDK 11 以上與 Maven（或直接用 IntelliJ IDEA / Eclipse 匯入 `pom.xml`）。

```bash
mvn package          # 編譯、跑測試、打包成 target/campus-submit.jar
```

1. 啟動後端（二選一）：
   - **S3 模式（預設）**：把 Learner Lab「AWS Details」裡的臨時憑證貼到 `%USERPROFILE%\.aws\credentials`，雙擊 `run-server.bat`，輸入 bucket 名稱。也可以事先設好環境變數 `S3_BUCKET`
   - **本機開發模式（不需要 AWS）**：雙擊 `run-server-local.bat`，檔案存在 `data/storage/`
   - Mac / Linux：`./run-server.sh`、`./run-server-local.sh`
2. 啟動前端：雙擊 `run-client.bat`（可以開好幾個，模擬多位使用者）
3. 登入畫面的伺服器網址保持 `http://localhost:8080`

| 帳號 | 身分 | 密碼 |
|---|---|---|
| T001 | 王老師（教師） | 1234 |
| S001、S002、S003 | 學生 | 1234 |

也可以在登入畫面按「立即註冊」自己建立學生帳號（密碼至少 8 個字元、需含英文字母和數字）。要註冊教師帳號，後端必須設定 `TEACHER_CODE`，註冊時勾「我是教師」並填入這組註冊碼。

第一次啟動後端時會自動建立這些帳號，以及一份「作業一：Java 物件導向練習」（7 天後截止）。資料存在執行目錄的 `data/`，刪掉這個資料夾就會回到初始狀態。

在 IDE 裡執行：後端跑 `homework.server.ServerMain`，前端跑 `homework.client.ClientMain`。

## 二、功能

| 學生 | 教師 |
|---|---|
| 輸入課程代碼加入課程、查看我的課程 | 建立課程、從學生清單勾選加入課程（可篩選、全選、用名單檔勾選）、移出學生 |
| 只看到自己修的課的作業 | 開啟／換新／關閉課程代碼，讓學生自己加入 |
| 瀏覽作業（依截止時間排序）、關鍵字搜尋、依課程篩選 | 在課程底下新增、修改、刪除作業（只能改自己的） |
| 查看作業詳細資訊與狀態 | 查看每份作業的繳交名單（該課程所有學生，含未繳交的） |
| 上傳作業、重新繳交（取代舊檔） | 下載學生繳交的檔案 |
| 截止前撤回繳交 | 匯出繳交名單 CSV（Excel 可直接開） |
| 下載自己繳交的檔案、查看繳交紀錄 | 查看已繳交人數 |

規則：
- 超過截止時間：不接受遲交的作業會拒絕繳交；接受遲交的作業會標記為「遲交」
- 檔案超過作業設定的大小上限、或是空檔案，會被拒絕
- 截止後不能撤回
- 密碼以 PBKDF2-HMAC-SHA256（每個帳號隨機加鹽、60 萬次運算）儲存，不存明碼；舊版 SHA-256 資料在後端啟動時自動升級

### 帳號安全（登入／註冊做了哪些防護）

| 攻擊 | 這個系統怎麼擋 | 程式在哪 |
|---|---|---|
| 資料庫（users.csv）被偷走 | 加鹽慢速雜湊 PBKDF2：同樣的密碼存起來也不一樣，彩虹表沒用，暴力猜一次要 0.2 秒以上 | `PasswordUtil` |
| SQL Injection | 本系統不用 SQL；對應的風險是「CSV 欄位注入」（在姓名裡塞逗號、換行來多造一筆資料），`CsvUtil` 會正確加引號跳脫，帳號另外只允許英數字（白名單） | `CsvUtil`、`AccountRules` |
| XSS（Swing 版） | Swing 的文字如果以 `<html>` 開頭會被當網頁顯示，還會去下載裡面的圖片。所有顯示別人輸入內容的元件都設定 `html.disable`，姓名也禁止 `< >` 等符號 | `UiUtil.safe()` |
| CSV 公式注入 | 匯出名單時，以 `= + - @` 開頭的儲存格前面加 `'`，Excel 只會當成文字 | `CsvUtil.joinForSpreadsheet()` |
| 暴力猜密碼 | 同一帳號 15 分鐘內錯 5 次鎖 15 分鐘；同一 IP 錯 100 次也鎖；同一 IP 每小時最多註冊 60 個帳號（電腦教室全班共用一個 IP 也能一起註冊） | `LoginThrottle` |
| 猜帳號是否存在 | 帳號不存在和密碼錯誤回一樣的訊息，而且花一樣的時間 | `AuthService.login()` |
| token 被偷、登出後還能用 | token 有 HMAC 簽章與 8 小時期限；登出或改密碼會讓該帳號所有舊 token 立刻失效 | `AuthService`、`TokenSigner` |
| 冒充教師 | 註冊一律是學生，除非填對伺服器設定的教師註冊碼 | `AuthService.register()` |
| 錯誤訊息洩漏內部資訊 | 伺服器錯誤只回「伺服器發生錯誤」，細節只寫在後端 log | `BaseHandler` |

提醒：正式上線請讓 ALB 走 HTTPS（ACM 免費憑證），否則密碼會以明文在網路上傳送；示範帳號的密碼 `1234` 也記得改掉。

## 三、程式架構

```
src/main/java/homework/
├─ common/                     前後端共用
│  ├─ model/      User(抽象)、Student、Teacher、Assignment、Submission、
│  │              Role / AssignmentStatus / SubmissionStatus（enum）、
│  │              Submittable（介面）、MenuHost（介面）
│  ├─ exception/  SubmissionException 及子類別：DeadlinePassedException、
│  │              FileTooLargeException、UnauthorizedException、LoginFailedException、
│  │              NotFoundException、StorageException、ValidationException、TooManyAttemptsException
│  ├─ dto/        前後端傳送的 JSON 資料（LoginRequest、RegisterRequest、AssignmentView…）
│  └─ JsonUtil、TimeFormat、AccountRules（帳號／姓名／密碼規則，前後端共用）
├─ server/                     後端（部署到 EC2）
│  ├─ ServerMain / ServerApp / ServerConfig
│  ├─ handler/    BaseHandler(抽象) → LoginHandler、AssignmentHandler、
│  │              SubmissionHandler、LocalFileHandler、HealthHandler
│  ├─ service/    AuthService、AssignmentService、SubmissionService、TokenSigner、
│  │              PasswordUtil（PBKDF2）、LoginThrottle（防暴力破解）
│  ├─ repository/ CsvRepository、CsvUtil、DataSet
│  └─ storage/    FileStorage(介面) → LocalFileStorage、S3FileStorage
└─ client/                     前端（在自己電腦上跑）
   ├─ ClientMain、LoadTest（壓力測試工具）
   ├─ api/        ApiClient（java.net.http.HttpClient）
   └─ ui/         LoginFrame（登入／註冊）、StudentFrame、TeacherFrame、AssignmentDialog、
                  ChangePasswordDialog、SwingMenuHost、UiUtil，
                  Theme（顏色字型，外觀用 FlatLaf）、BrandPanel、AppHeader、FormField、
                  RoundedPanel、StatCard
```

每一層只做一件事：handler 解析請求、service 判斷規則、repository / storage 存取資料、ui 只負責畫面。

### 對應 Java 課評分項目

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

### 繳交流程（前端 `ApiClient.submit()`）

```
學生端                          後端                         檔案儲存（本機 /files 或 S3）
  │ 1. POST /api/submissions/upload-url ─►│ 檢查身分、截止時間、檔案大小
  │◄─ 上傳網址 + 簽章過的上傳憑證 ────────│
  │ 2. PUT 檔案 ───────────────────────────────────────────────►│（S3 模式不經過後端）
  │ 3. POST /api/submissions/confirm ────►│ 確認檔案真的存在、大小正確，寫入 CSV
```

- 大檔案不經過後端，截止前的尖峰流量只會打到 S3（E3）
- 學生拿到的是 10 分鐘內有效、只能上傳到 `submissions/{作業ID}/{自己學號}/` 的網址，手上沒有任何 AWS 金鑰（G4）
- 本機模式的 `/files/upload?t=...` 用 HMAC 簽章模擬 S3 Presigned URL，所以前端程式在兩種模式下完全一樣

### API 一覽

| 方法 | 路徑 | 誰能用 |
|---|---|---|
| GET | `/health` | ALB 健康檢查 |
| POST | `/api/login`、`/api/register` | 所有人 |
| POST | `/api/logout`、`/api/password`（修改密碼） | 已登入的人 |
| GET | `/api/courses` | 教師（自己開的課）、學生（自己修的課） |
| POST / PUT / DELETE | `/api/courses`、`/api/courses/{id}` | 教師（建立、改名、刪除課程） |
| GET / POST | `/api/courses/{id}/students` | 教師（看名單、加入學生） |
| GET | `/api/courses/{id}/candidates` | 教師（所有學生帳號，標出誰已在課程裡，給勾選用） |
| DELETE | `/api/courses/{id}/students/{學號}` | 教師（移出學生） |
| POST / DELETE | `/api/courses/{id}/join-code` | 教師（開啟或換新／關閉課程代碼） |
| POST | `/api/courses/join` | 學生（輸入課程代碼加入） |
| GET | `/api/assignments?q=關鍵字&course=課程編號` | 學生（只看到自己修的課）、教師 |
| POST / PUT / DELETE | `/api/assignments`、`/api/assignments/{id}` | 教師 |
| GET | `/api/assignments/{id}/roster`、`/export` | 教師（名單含分數，匯出含分數與評語） |
| PUT / DELETE | `/api/assignments/{id}/grades/{學號}` | 教師（評分或改分數／清除成績） |
| POST | `/api/submissions/upload-url`、`/confirm` | 學生 |
| GET | `/api/submissions/mine` | 學生 |
| DELETE | `/api/submissions/{作業ID}` | 學生（撤回） |
| GET | `/api/submissions/{作業ID}/{學號}/download` | 本人、該作業的教師 |

登入後的請求要帶 `Authorization: Bearer <token>`。token 是 HMAC 簽章的無狀態憑證，伺服器不用記住登入狀態，所以 Auto Scaling 加開的機器也能直接驗證。

## 四、後端設定（環境變數）

| 變數 | 預設 | 說明 |
|---|---|---|
| `PORT` | 8080 | 監聽的連接埠 |
| `DATA_DIR` | `data` | CSV（與本機模式附件）的資料夾；多台 EC2 時指向 EFS |
| `STORAGE` | `s3` | `s3`（正式環境）或 `local`（本機開發，不需要 AWS） |
| `S3_BUCKET` | | 存放作業檔案的 bucket；`STORAGE=s3` 時必填，啟動時會先確認連得到 |
| `AWS_REGION` | `us-east-1` | Learner Lab 通常是 us-east-1 |
| `TOKEN_SECRET` | 隨機 | 簽章密鑰；**多台 EC2 必須設成同一個值**，建議 32 個字元以上 |
| `TEACHER_CODE` | （不開放） | 教師註冊碼；不設定就只能註冊學生帳號 |
| `TRUST_PROXY` | `false` | 放在 ALB 後面時設 `true`，暴力破解防護才會用 `X-Forwarded-For` 認出真正的使用者 IP |
| `APP_TIMEZONE` | `Asia/Taipei` | 判斷截止時間用的時區（EC2 預設 UTC，不設會差 8 小時） |

在自己電腦用 S3：先把 Learner Lab「AWS Details」裡的臨時憑證貼到 `~/.aws/credentials`（約 4 小時過期，過期要重貼），再執行 `run-server.bat`。

## 五、部署到 AWS（Learner Lab）

1. **S3**：建立 bucket，保持「封鎖所有公開存取」。把 `target/campus-submit.jar` 上傳到 `s3://你的bucket/app/campus-submit.jar`
2. **EFS**：建立檔案系統，Security Group 允許 EC2 的 NFS（2049）連入
3. **先開一台 EC2 測試**：Amazon Linux 2023、t3.micro，IAM 執行個體設定檔選 `LabInstanceProfile`，User Data 貼上 `deploy/userdata.sh`（先改掉最上面 5 個變數）。Security Group 開放 8080。開機後用前端連 `http://公有IP:8080`
4. **Launch Template**：用同一份 User Data 建立
5. **Target Group + ALB**：Target Group 用 HTTP 8080，健康檢查路徑 `/health`；ALB 監聽 80 轉到 Target Group
6. **Auto Scaling Group**：最少 1、最多 3；Target Tracking 設 CPU 50%；Scheduled Action 在截止前 1 小時把最少台數調成 2
7. **前端**：登入畫面的伺服器網址改成 ALB 的 DNS 名稱（例如 `http://xxx.us-east-1.elb.amazonaws.com`）
8. **壓力測試**：
   ```bash
   # 先建測試帳號（EC2 上 userdata-single.sh 會自動做）
   java -cp target/campus-submit.jar homework.tools.SeedData --data-dir data-loadtest --students 200
   # 200 人同時繳交 1 MB 檔案，結果附加到 loadtest-results.csv
   java -cp target/campus-submit.jar homework.client.LoadTest --server http://伺服器網址 --users 200 --size-kb 1024 --label s3
   ```
   完整步驟（含越權測試、截圖清單）見 `AWS部署與壓力測試教學.md`
   同時打開 CloudWatch 截圖 CPU 與執行個體數量的變化，作為 E3 的證據

做完記得把 ASG 台數調成 0、刪除 ALB，避免一直扣 Lab 額度。

G4 報告用的 IAM 政策設計（後端角色、教師群組、學生不發金鑰）寫在 `deploy/iam-policies.json`。

## 六、測試

`mvn test` 會跑 64 項自動測試。`GradeTest` 測評分：老師打分數與評語、學生看到成績、評分後不能重交、權限、分數範圍、匯出。`EdgeCaseTest` 測實際使用的邊界情況：上傳到一半斷線、30 人同時繳交、憑證被別人拿去用或過期、檔名夾帶路徑、空檔案、剛好截止那一秒、資料檔被改壞。`OopModelTest` 不啟動伺服器，直接驗證物件導向設計：工廠方法、多型、介面、例外階層、排序。`CourseTest` 測課程與選課：學生只看到自己課的作業、匯入名單、課程代碼、權限、舊資料轉換。`AccountSecurityTest` 專門測帳號安全：註冊、重複帳號、弱密碼、教師註冊碼、密碼雜湊加鹽、舊 SHA-256 自動升級、暴力破解鎖定、登出／改密碼後舊 token 失效、竄改 token、CSV 公式注入。

`SystemIntegrationTest` 會真的啟動後端，用前端的 `ApiClient` 走完整流程：登入、繳交、下載比對內容、匯出 CSV、檔案過大、截止後拒絕、可遲交標記、重新繳交刪除舊檔、撤回、權限檢查、偽造上傳網址、重啟後資料與登入仍有效。
