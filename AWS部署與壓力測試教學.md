# AWS 部署與壓力測試教學（Learner Lab 版）

這份教學帶你一步一步把「校園作業繳交系統」架到 AWS Academy Learner Lab，並且產出雲端課專題要的證據：架構圖、關鍵設定截圖、壓力測試數據、越權測試截圖。

> 每一步後面標了 📸 的地方就是要截圖的地方，截完放進同一個資料夾，最後整包交給寫報告的組員。

---

## 目錄

0. [先看懂：每一步對應哪個評分概念](#0-先看懂每一步對應哪個評分概念)
1. [事前準備清單](#1-事前準備清單)
2. [第一步：在自己電腦先跑一次（不用 AWS）](#2-第一步在自己電腦先跑一次不用-aws)
3. [第二步：開 Learner Lab、建立 S3 bucket](#3-第二步開-learner-lab建立-s3-bucket)
4. [第三步：開一台 EC2 跑伺服器](#4-第三步開一台-ec2-跑伺服器)
5. [第四步：開一台「壓力測試機」](#5-第四步開一台壓力測試機)
6. [第五步：壓力測試（E3）](#6-第五步壓力測試e3)
7. [第六步：權限測試（G4）](#7-第六步權限測試g4)
8. [選配：ALB + Auto Scaling + EFS（多台機器）](#8-選配alb--auto-scaling--efs多台機器)
9. [收尾：關機省額度](#9-收尾關機省額度)
10. [常見問題](#10-常見問題)
11. [交給組員的資料清單](#11-交給組員的資料清單)

---

## 0. 先看懂：每一步對應哪個評分概念

我們的專題問題是：

> **截止前大量學生同時交作業時，讓檔案直接傳到 S3、不經過伺服器，能撐住多少人？代價是什麼？**

整個系統的繳交流程只有三步，後面所有測試都圍繞這三步：

```
學生電腦                         EC2（我們的 Java 後端）                 S3
   │ 1. 我要交作業（只傳檔名、大小）──▶ 檢查：有修課？沒截止？沒超過大小？
   │ ◀── 回傳「預簽網址」（10 分鐘有效、只能放到指定位置、大小固定）
   │ 2. 檔案直接 PUT 到預簽網址 ─────────────────────────────────────▶ 存檔
   │ 3. 我傳好了 ──────────────────▶ 跟 S3 確認檔案真的在、大小對，寫入紀錄
```

| 你做的事 | 產出的證據 | 對應概念 |
|---|---|---|
| 檔案放 S3、名單放 CSV（EC2 硬碟／EFS） | 架構圖、S3 截圖 | **F1** 物件／區塊／檔案儲存 |
| 「本機模式」vs「S3 模式」各跑 50／100／200 人，再加一組 300 人 × 10 MB 壓力極限 | 回應時間、失敗率、EC2 網路流量比較表 | **E3** 可擴展性與彈性 |
| S3 封鎖公開存取、bucket policy、越權測試 | 設定截圖、越權測試結果表 | **G4** IAM 最小權限 |

**本機模式**＝檔案經過 EC2 存在 EC2 硬碟上（傳統做法，對照組）。
**S3 模式**＝檔案直接傳到 S3（我們的做法）。
同一台 EC2、同一份程式，只差一個設定 `STORAGE=local` 或 `STORAGE=s3`，所以比較是公平的。

---

## 1. 事前準備清單

| 項目 | 怎麼確認 |
|---|---|
| Java 17 以上、Maven | VS Code 終端機輸入 `java -version`、`mvn -v` 都有版本號 |
| 程式能打包 | 在 `C:\Project\school_homework_system` 執行 `mvn package`，出現 `BUILD SUCCESS`，而且 `target\campus-submit.jar` 存在 |
| 測試全過 | `mvn package` 時會自動跑全部測試，最後一行 `Tests run: …` 要是 `Failures: 0, Errors: 0` |
| AWS Academy 帳號 | 能登入 AWS Academy，看得到 Learner Lab 課程 |
| 截圖資料夾 | 建一個資料夾，例如 `C:\Project\證據截圖`，之後截圖都放這裡 |
| 時間 | 整套做完約 3～4 小時；Learner Lab 一次 4 小時，**時間到會自動關機**，可以分兩天做 |

這次新增的工具（都包在同一個 `campus-submit.jar` 裡）：

| 工具 | 做什麼 | 在哪裡用 |
|---|---|---|
| `homework.tools.SeedData` | 產生測試資料：學生 `LT0001`～`LT0300`、老師 `LTTEACHER`、課程 `CLOAD`、作業 `ALOAD`。密碼都是 `Load1234` | 自己電腦（`tools\seed-testdata.bat`）、EC2（User Data 自動跑） |
| `homework.client.LoadTest` | 壓力測試：N 個學生「同時」交作業，三個步驟分開計時，結果寫進 `loadtest-results.csv` | 自己電腦（`tools\run-loadtest.bat`）、壓力測試機（`./run-loadtest.sh`） |
| `homework.tools.SecurityCheck` | 越權測試：故意送 12 種不該成功的請求（加選做的過期測試共 13 種），確認都被擋 | 自己電腦（`tools\security-check.bat`） |

> **為什麼測試帳號不用「註冊」建立？** 系統有防灌帳號機制：同一個 IP 一小時能註冊的帳號數有上限。這是故意的安全設計，所以測試資料由 `SeedData` 直接寫進 CSV。測試資料放在 `data-loadtest` 資料夾，**不會動到你真正的 `data` 資料夾**。

---

## 2. 第一步：在自己電腦先跑一次（不用 AWS）

先確認工具都能動，順便練習流程。在 VS Code 開 PowerShell 終端機，位置在專案資料夾：

```powershell
cd C:\Project\school_homework_system
mvn package
```

**① 產生 300 個測試帳號**

```powershell
.\tools\seed-testdata.bat
```

看到「完成！」和「學生帳號 LT0001 ～ LT0300」就成功了。

**② 開一個「測試用伺服器」**（本機模式）

```powershell
.\tools\start-test-server.bat local
```

這個視窗不要關。

**③ 另開一個終端機，跑壓力測試**

```powershell
.\tools\run-loadtest.bat
```

它會問三個問題，全部直接按 Enter 用預設值就好（伺服器 `http://localhost:8080`、標籤 `test`、檔案 1024 KB）。它會自動依序跑 50、100、200 人。

跑完會再問要不要跑「300 人 × 10 MB」壓力極限，**在自己電腦練習時按 Enter（不跑）**：這組一次要傳約 3 GB，本機模式還會在硬碟多出 3 GB 檔案，留到 AWS 上再跑。

跑完你會看到類似這樣的表：

```
================ 測試結果 ================
繳交次數 200｜成功 200｜失敗 0｜失敗率 0.0%
全部完成花 1.2 秒｜吞吐量 168.0 次/秒（168.0 MB/秒）
回應時間（毫秒）          平均     P50     P90     P95     P99    最大
整次繳交                     700     713     897     949    1001    1040
  1.申請網址(後端)             222     217     361     397     522     579
  2.上傳檔案                 206     197     286     317     351     459
  3.確認(後端)               254     252     371     398     484     498
```

**看懂這張表：**

- **失敗率**：越低越好。0% 代表全部交成功。
- **P95**：100 個人裡面，95 個人比這個時間快。報告用 P95 比平均更有說服力，因為「最慢那群人」才是截止前會抱怨的人。
- **三個步驟分開看**：步驟 1、3 是後端在處理；步驟 2 是檔案傳輸。S3 模式下步驟 2 完全不經過後端，這就是我們要證明的重點。

**④ 跑越權測試**

```powershell
.\tools\security-check.bat
```

本機模式會有 11 項 [OK]、4 項 [--] 略過（那 4 項要 S3 才能測）。

**⑤ 用完把測試伺服器視窗按 Ctrl+C 關掉。** 這裡的數字是「在你自己電腦」的結果，只是練習，報告要用的是 AWS 上的數字。

---

## 3. 第二步：開 Learner Lab、建立 S3 bucket

### 3-1 啟動 Lab

1. 登入 AWS Academy → 進入 Learner Lab 課程 → **Modules → Launch AWS Academy Learner Lab**
2. 按 **Start Lab**，等左上角的圓點從紅色變**綠色**
3. 按 **AWS**（綠點旁邊的字），會開新分頁進入 AWS 主控台
4. 右上角確認區域是 **美國東部（維吉尼亞北部）us-east-1**。之後所有服務都要在同一個區域

### 3-2 建立 S3 bucket

1. 主控台上方搜尋 **S3** → **建立儲存貯體**
2. 名稱：全世界不能重複，例如 `campus-submit-g7-1220`（只能小寫英文、數字、減號）。**記下這個名字**，後面一直會用到
3. **封鎖公開存取設定**：保持 **「封鎖所有公開存取」打勾**（這是 G4 重點）
4. 其他保持預設 → **建立儲存貯體**

📸 **截圖 1**：bucket 的「許可」分頁，顯示「封鎖所有公開存取：開啟」

### 3-3 上傳程式

1. 進入 bucket → **建立資料夾** `app`
2. 進入 `app` → **上傳** → 選 `C:\Project\school_homework_system\target\campus-submit.jar` → 上傳

完成後應該有 `s3://你的bucket/app/campus-submit.jar`。

> 之後程式有改，就重新 `mvn package`，再上傳覆蓋這個檔，然後 EC2 重開（或終止再開一台）。

### 3-4 設定 bucket policy（G4 證據）

Learner Lab 不能自己建 IAM 角色，EC2 只能用老師給的 `LabRole`，而 `LabRole` 權限很大。所以我們改在 **bucket 這一端** 加上限制，證明「就算拿到權限很大的身分，也只能在規定的資料夾裡動作」：

1. bucket → **許可** → **儲存貯體政策** → **編輯**
2. 打開專案裡的 `deploy/bucket-policy.json`，把裡面所有 `BUCKET` 換成你的 bucket 名稱，整份貼上 → **儲存變更**

這份政策做兩件事：

| 規則 | 意思 |
|---|---|
| `DenyNonHttps` | 不是 HTTPS 的連線一律拒絕（防止檔案在網路上被偷看） |
| `OnlyAllowedFolders` | 只能把檔案放進 `submissions/`（作業）、`app/`（程式）、`results/`（測試結果）三個資料夾，其他地方一律拒絕，**連管理者都一樣** |

📸 **截圖 2**：儲存貯體政策的內容

**驗證政策有效**：在 bucket 根目錄按「上傳」隨便傳一個小檔案（不要放進資料夾），應該會**失敗並顯示 Access Denied**。

📸 **截圖 3**：上傳到根目錄被拒絕的畫面

---

## 4. 第三步：開一台 EC2 跑伺服器

### 4-1 建立安全群組（防火牆）

1. 搜尋 **EC2** → 左邊 **安全群組** → **建立安全群組**
2. 名稱 `campus-server-sg`，VPC 用預設
3. **傳入規則** → 新增規則：
   - 類型 **自訂 TCP**、連接埠 **8080**、來源 **0.0.0.0/0**（任何地方都能連，讓前端和壓力測試機能連進來）
4. 傳出規則保持預設（全部允許）→ 建立

> 不需要開 22（SSH）。我們用瀏覽器裡的「EC2 Instance Connect」連進去，它會自動處理。如果 Instance Connect 連不上，再加一條：類型 SSH、來源「我的 IP」。

📸 **截圖 4**：安全群組的傳入規則

### 4-2 啟動 EC2

1. EC2 → **執行個體** → **啟動執行個體**
2. 名稱：`campus-server`
3. AMI：**Amazon Linux 2023**（預設那個）
4. 執行個體類型：**t3.small**（2 vCPU、2 GB 記憶體）。t3.micro 只有 1 GB 記憶體，跑 Java 加上 200 人同時登入會很吃緊
5. 金鑰對：選 **vockey**（Learner Lab 內建的）
6. 網路設定 → **編輯** → 自動指派公有 IP：**啟用**；安全群組選剛剛的 `campus-server-sg`
7. 展開 **進階詳細資訊**：
   - **IAM 執行個體設定檔**：選 **LabInstanceProfile**（沒選的話伺服器會因為沒有 S3 權限而啟動失敗）
   - **使用者資料**：打開專案裡的 `deploy/userdata-single.sh`，**把第一行的 `你的-bucket-名稱` 換成你的 bucket 名稱**；`TEACHER_CODE=` 那一行後面填上教師註冊碼（說明見 [4-6](#4-6-教師註冊碼)），整份貼上
8. **啟動執行個體**

User Data 會在開機時自動：安裝 Java → 從 S3 下載 jar → 建立 300 個測試帳號（`LT0001`～`LT0300`）→ 設定成系統服務並啟動。大約要 **2～3 分鐘**。

📸 **截圖 5**：執行個體詳細資料頁，看得到「IAM 角色：LabRole」、執行個體類型、公有 IP

### 4-3 確認伺服器活著

1. 在執行個體頁面複製 **公有 IPv4 地址**，例如 `3.91.12.34`
2. 瀏覽器打開 `http://3.91.12.34:8080/health`，看到 `OK` 就成功

如果打不開，等 1 分鐘再試。還是不行，看 [常見問題](#10-常見問題)。

### 4-4 用前端連看看

在自己電腦執行 `run-client.bat`，登入畫面的伺服器網址填 `http://3.91.12.34:8080`，帳號 `LT0001`、密碼 `Load1234`。應該能看到「壓力測試課程」的「壓力測試作業」。試著交一個檔案，再回 S3 主控台看 `submissions/ALOAD/LT0001/` 底下有沒有出現檔案。

> 登入時會跳出「連線沒有加密」的提醒，因為我們用的是 http。這是 Learner Lab 的限制（要 HTTPS 需要自己的網域和憑證），報告的取捨段落可以提一句。

📸 **截圖 6**：前端交作業成功的畫面 + S3 裡出現檔案的畫面（這張是 F1 的證據：作業檔案在物件儲存）

### 4-5 學會連進 EC2（後面會用到）

執行個體頁面 → 勾選 `campus-server` → 上方 **連線** → **EC2 Instance Connect** → **連線**。會開一個黑色的終端機視窗。常用指令：

```bash
sudo systemctl status campus-submit          # 伺服器狀態（看到 active (running) 就是好的）
sudo journalctl -u campus-submit -n 50       # 看伺服器最近 50 行 log
sudo cat /var/log/campus-setup.log           # 看開機安裝過程（出錯時看這裡）
sudo campus-mode local                       # 切換成本機模式（檔案存 EC2 硬碟）
sudo campus-mode s3                          # 切換回 S3 模式
ls /opt/campus-submit/data                   # CSV 資料檔
```

---

### 4-6 教師註冊碼

**它是做什麼的？** 在登入畫面按「立即註冊」時，預設只能建立**學生**帳號。要註冊**老師**帳號，必須勾「我是教師」並輸入正確的教師註冊碼。註冊碼是伺服器的設定 `TEACHER_CODE`，只有知道的人才能開老師帳號。

| 設定 | 結果 |
|---|---|
| 沒設定（留空） | 任何人都只能註冊學生帳號，不能註冊老師 |
| 有設定 | 勾「我是教師」並填對註冊碼，才會建立老師帳號；填錯會被拒絕 |

**怎麼取註冊碼：**

- 用**英文字母加數字**、**12 個字以上**，例如 `Tc7Rq2mX9vLp`。不要有空白或符號（User Data 是 bash 腳本，空白會出錯）
- **不要用好猜的值**，像 `password`、`1234`、`teacher`、組名、學號。repo 是公開的，別人看得到程式，但看不到你在 EC2 上設定的註冊碼
- **不要把註冊碼寫進任何要推上 GitHub 的檔案**，只告訴需要開老師帳號的人

**在 EC2 上設定：**

- 開機前：在 `deploy/userdata-single.sh` 的 `TEACHER_CODE=` 那一行填上註冊碼，例如 `TEACHER_CODE=Tc7Rq2mX9vLp`（多台版 `deploy/userdata.sh` 一樣在最上面）
- 已經開好的機器要改：用 Instance Connect 連進伺服器，執行（把 `新的註冊碼` 換掉）：

```bash
sudo sed -i "s/^Environment=TEACHER_CODE=.*/Environment=TEACHER_CODE=新的註冊碼/" /etc/systemd/system/campus-submit.service
sudo systemctl daemon-reload && sudo systemctl restart campus-submit
```

**在自己電腦設定：** 在 PowerShell 先設好再啟動伺服器（只對這個視窗有效）：

```powershell
$env:TEACHER_CODE = "你的註冊碼"
.\run-server-local.bat
```

> 壓力測試和越權測試用的老師帳號 `LTTEACHER` 是 SeedData 直接建的，不受註冊碼影響。

## 5. 第四步：開一台「壓力測試機」

**為什麼不在自己電腦跑壓力測試？** 家裡網路上傳通常只有 20～100 Mbps。200 人 × 1 MB = 200 MB，光是從你家傳出去就要 20 秒以上，量到的是「你家網路有多慢」而不是「系統撐不撐得住」。壓力測試機和伺服器都在 AWS 同一個區域，網路很快，量到的才是系統本身。

1. 啟動另一台 EC2：
   - 名稱 `campus-loadgen`
   - Amazon Linux 2023、**t3.medium**（壓力測試機要同時扮演最多 300 個學生，給它大一點）
   - 金鑰對 vockey、安全群組用 **default**（它不需要被別人連）
   - IAM 執行個體設定檔 **LabInstanceProfile**
   - 使用者資料貼 `deploy/loadgen-userdata.sh`，**一樣把 `你的-bucket-名稱` 換掉**
2. 等 2 分鐘，用 EC2 Instance Connect 連進 `campus-loadgen`
3. 確認工具在：

```bash
cd /home/ec2-user
ls        # 應該看到 campus-submit.jar 和 run-loadtest.sh
```

4. 查伺服器的 **私有 IPv4 地址**（在 `campus-server` 的詳細資料頁，例如 `172.31.20.15`）。同一個區域內用私有 IP 連比較快，也不會被算對外流量。

> 用私有 IP 連 8080 需要安全群組允許。我們的 `campus-server-sg` 已經開放 0.0.0.0/0，所以可以直接連。

---

## 6. 第五步：壓力測試（E3）

### 6-1 測試計畫

| 模式 | 50 人 | 100 人 | 200 人 | 壓力極限：300 人 × 10 MB |
|---|---|---|---|---|
| 本機模式（檔案經過 EC2） | ✔ | ✔ | ✔ | ✔（只跑 1 次） |
| S3 模式（檔案直傳 S3） | ✔ | ✔ | ✔ | ✔（只跑 1 次） |

- 檔案大小：**1024 KB（1 MB）**，接近一般程式作業壓縮檔。有時間的話再用 **5120 KB（5 MB）** 跑一輪，差距會更明顯
- 每個組合跑 **3 次**，報告取中位數（避免某一次剛好網路抖動）
- 每人交 1 次（`--rounds 1`），最接近「截止前每人交一次」的真實情況
- **壓力極限組（300 人 × 10 MB）**：目的是找出本機模式「撐不住的點」。人數比主表多 1.5 倍、檔案大 10 倍，一次共約 3 GB：大到能讓本機模式的網路、硬碟和 32 條處理執行緒排隊，又不會花太久或塞滿預設 8 GiB 的硬碟。這組比主表久一點，**每種模式只跑 1 次**。跑出逾時、失敗率升高不是壞事，那正是我們要的證據

### 6-2 先跑 S3 模式

伺服器預設就是 S3 模式。在 **壓力測試機** 上：

```bash
./run-loadtest.sh http://172.31.20.15:8080 s3
```

（把 IP 換成你的伺服器私有 IP）它會自動跑 50、100、200 人，每次中間休息 10 秒，**最後再自動跑一組「300 人 × 10 MB」**。

第 2、3 次重複跑時不用再跑 300 人那組，在最後加上 `1024 nolimit`：

```bash
./run-loadtest.sh http://172.31.20.15:8080 s3 1024 nolimit
```

> 300 人那組的登入是「50 人一批」分批登入（`--login-concurrency 50`），因為 300 人同時算密碼雜湊可能排隊超過 60 秒而逾時。登入只是準備動作，**繳交階段仍然是 300 人同時起跑**，報告看繳交那幾欄就好。

### 6-3 再跑本機模式

到 **伺服器** 的 Instance Connect 視窗：

```bash
sudo campus-mode local
```

看到「已切換為 STORAGE=local」後，回 **壓力測試機**：

```bash
./run-loadtest.sh http://172.31.20.15:8080 local
```

跑完記得切回來：`sudo campus-mode s3`

> 切換模式會重開伺服器，登入狀態會清掉，但測試帳號和資料都還在（存在 CSV 裡）。

### 6-4 同時看 CloudWatch（最重要的對照證據）

跑測試的時候，到 EC2 → 勾選 `campus-server` → 下方 **監控** 分頁。重點看兩張圖：

| 圖表 | 預期看到什麼 | 代表什麼 |
|---|---|---|
| **網路輸入（NetworkIn）** | 本機模式時衝很高（200 人 × 1 MB ≈ 200 MB 都進了 EC2；300 人 × 10 MB 更是 3 GB）；S3 模式時幾乎平的（只有幾 KB 的 JSON） | 檔案到底有沒有經過伺服器，一眼就看得出來 |
| **CPU 使用率** | 兩種模式在「登入階段」都會衝高；本機模式在「繳交階段」比較高 | 伺服器的負擔差在哪 |

📸 **截圖 7**：本機模式跑 200 人時的 NetworkIn
📸 **截圖 8**：S3 模式跑 200 人時的 NetworkIn
📸 **截圖 9**：CPU 使用率（兩種模式都在同一張圖的不同時段，標註一下哪段是哪個模式）
📸 **截圖 15**：「300 人 × 10 MB」時的 NetworkIn 和 CPU，本機模式和 S3 模式各一張
📸 **截圖 16**：「300 人 × 10 MB」跑完時終端機上的結果表（本機、S3 各一張，要看得到失敗數和失敗原因）

> CloudWatch 預設 5 分鐘一個點，看不到細節的話，把時間範圍調成「1 小時」、統計改成「最大值」。兩個模式之間隔 5 分鐘以上再跑，圖才分得開。

### 6-5 把結果帶回來

在壓力測試機上：

```bash
aws s3 cp loadtest-results.csv s3://你的bucket/results/
aws s3 cp . s3://你的bucket/results/ --recursive --exclude "*" --include "raw-*.csv"
```

再到 S3 主控台 `results/` 資料夾下載回自己電腦，用 Excel 打開。`loadtest-results.csv` 每一列是一次測試，重要欄位：

| 欄位 | 意思 |
|---|---|
| `label` | s3 或 local |
| `users` | 同時幾人 |
| `fail_rate_pct` | 失敗率（%） |
| `p95_ms` | 整次繳交的 P95 回應時間 |
| `url_p95_ms`／`put_p95_ms`／`confirm_p95_ms` | 三個步驟各自的 P95 |
| `throughput_per_s` | 每秒完成幾次繳交 |
| `login_avg_ms` | 登入平均時間 |

`raw-s3-200.csv` 這類檔案是每一筆請求的明細，組員想畫「回應時間分布圖」可以用。

### 6-6 給組員的數據表範本

| 模式 | 人數 | 失敗率 | P95（ms） | 上傳步驟 P95 | 後端步驟 P95（1+3） | 吞吐量（次/秒） | EC2 NetworkIn 高峰 |
|---|---|---|---|---|---|---|---|
| 本機 | 50 | | | | | | |
| 本機 | 100 | | | | | | |
| 本機 | 200 | | | | | | |
| S3 | 50 | | | | | | |
| S3 | 100 | | | | | | |
| S3 | 200 | | | | | | |
| 本機 | 300 × 10 MB | | | | | | |
| S3 | 300 × 10 MB | | | | | | |

壓力極限組另外記下：上傳步驟平均（`put_avg_ms`）與 P95（`put_p95_ms`）、失敗數（`fail`）和失敗原因、登入失敗數（`login_fail`）、CloudWatch 的 CPU 最高點和 NetworkIn 最高點。在 `loadtest-results.csv` 裡，這組的 `label` 是 `s3-300x10MB` 或 `local-300x10MB`。

### 6-7 先預告你可能會看到的現象（寫取捨用）

這些是從程式設計推得出來的，實際數字以你量到的為準：

1. **登入比交作業還慢。** 密碼用 PBKDF2 跑 60 萬次雜湊（防止資料外洩時密碼被破解），每次登入要吃掉約 0.2～0.5 秒的 CPU。200 人同時登入，t3.small 的 2 顆 CPU 要排隊好幾秒。這是「**安全 vs 尖峰效能**」的取捨（C4 很好的素材）：實際上學生會提早登入，不會全部擠在同一秒，而且登入一次 8 小時有效。
2. **S3 模式的「上傳」步驟不會因為人多而拖慢後端。** 本機模式下，200 MB 的檔案全部擠進一台 EC2 的網路和硬碟；S3 模式下 S3 會自己分散處理。這就是 E3 的「彈性」。
3. **CSV 是真正的瓶頸。** 每個請求都要「上鎖 → 讀整份 CSV → 寫回 → 解鎖」，一次只能一個人寫。加機器（Auto Scaling）可以分散 CPU，但 CSV 鎖不會因為機器變多而變快，這叫「**可擴展但不彈性**」。報告可以寫：如果要再往上撐，下一步是把 CSV 換成 DynamoDB 或 RDS，代價是複雜度和費用。
4. **300 人 × 10 MB 是用來找極限的。** 本機模式下 3 GB 全部要擠進一台 t3.small 的網路和硬碟，很可能出現上傳變很慢、逾時或失敗；S3 模式下後端只處理幾 KB 的 JSON，上傳步驟應該還撐得住。兩邊差距越大，越能證明直傳 S3 的價值。
5. **如果某一組失敗率突然升高**，看 `失敗原因` 那幾行。常見的是「逾時」（伺服器排隊太久）。這不是測試失敗，而是你找到了「撐不住的那個點」，正是報告要的答案。

---

### 6-8 跑完 300 人那組要清檔

300 人 × 10 MB 跑一次，S3 和 EC2 硬碟各會多出約 3 GB 測試檔案。預設 8 GiB 的硬碟放得下，但不清的話空間會越來越少，**每種模式跑完就清**：

**本機模式跑完**，在 **伺服器** 的 Instance Connect 視窗：

```bash
sudo rm -rf /opt/campus-submit/data/storage/submissions/ALOAD
df -h /                      # 確認硬碟空間回來了
```

**S3 模式跑完**，在 **壓力測試機**（換成你的 bucket 名字）：

```bash
aws s3 rm s3://你的bucket/submissions/ALOAD/ --recursive
```

> 刪掉的只是測試學生交的檔案，測試帳號還在，之後要再跑壓力測試可以直接跑（每次會重新上傳）。

## 7. 第六步：權限測試（G4）

### 7-1 自動越權測試

在 **自己電腦**（或壓力測試機）執行，伺服器要是 **S3 模式**：

```powershell
.\tools\security-check.bat
```

伺服器網址填 `http://你的EC2公有IP:8080`。

壓力測試機上用：

```bash
java -Dfile.encoding=UTF-8 -cp campus-submit.jar homework.tools.SecurityCheck --server http://172.31.20.15:8080
```

會依序測試這些「不該成功」的請求：

| 測試項目 | 預期 | 防線在哪 |
|---|---|---|
| 沒登入就呼叫 API | 403 | 後端 token 驗證 |
| 竄改登入憑證 | 403 | token 有 HMAC 簽章 |
| 學生呼叫「建立作業」 | 403 | 後端角色檢查 |
| 繳交沒修的課的作業 | 403 | 後端選課檢查 |
| 申請上傳超過大小上限的檔案 | 413 | 後端檢查大小 |
| 學生 A 下載學生 B 的作業 | 403 | 後端身分檢查 |
| 用預簽網址上傳大小不同的檔案 | 403 | **S3**：大小已簽進網址 |
| 把預簽網址改成別人的路徑 | 403 | **S3**：路徑已簽進網址 |
| 不帶簽章直接上傳到 bucket | 403 | **S3**：封鎖公開存取 |
| 竄改上傳憑證（ticket） | 403 | 後端簽章驗證 |
| 學生 B 拿學生 A 的憑證確認 | 403 | 後端身分比對 |
| 不帶簽章直接讀取 S3 上的作業 | 403 | **S3**：封鎖公開存取 |
| （對照組）正常上傳、正常確認、正常下載 | 200 | 證明不是「全部都擋」 |

📸 **截圖 10**：最後那張「權限測試結果」表，要看得到「通過 X 項、未通過 0 項」

**預簽網址過期測試**（選做，要等 11 分鐘）：

```powershell
.\tools\security-check.bat --wait-expiry
```

📸 **截圖 11**：「使用過期的預簽網址上傳 → 403」

> 如果「上傳大小不同的檔案」那一項顯示 [X]，代表 S3 沒有檢查大小。不用緊張，第 3 步「確認」時後端還會再跟 S3 比對一次實際大小，不對就不登記（這叫「縱深防禦」）。把這個結果照實寫進報告也是很好的討論。

### 7-2 G4 報告要講的重點（給組員）

1. **學生手上永遠沒有 AWS 金鑰**，只有後端核發的預簽網址：10 分鐘過期、只能放到 `submissions/作業/自己學號/` 底下指定的位置、大小固定。
2. **EC2 上也沒有寫死金鑰**：程式用 SDK 自動取得 `LabRole` 的臨時憑證。
3. **Learner Lab 的限制**：不能自己建 IAM 角色，`LabRole` 權限比需要的大很多。我們的補救是 bucket policy（只能寫三個資料夾、只能 HTTPS）。如果是正式環境，應該改用 `deploy/iam-policies.json` 裡的「後端只能讀寫 `submissions/*`」最小權限角色。這段差異本身就是很好的取捨討論。
4. **三個概念怎麼互相牽動**：因為上傳不經過伺服器（E3），權限一定要用預簽網址鎖住（G4），而預簽網址這種做法只有物件儲存才有（F1）。

📸 **截圖 12**：IAM → 角色 → LabRole 的權限頁面（用來說明「Learner Lab 給的權限很大」）。如果 Learner Lab 不讓你看 IAM，就略過這張。

---

## 8. 選配：ALB + Auto Scaling + EFS（多台機器）

時間夠才做。做這段能多拿到「機器數量自動增加」的證據，但前面的單台測試已經足夠回答我們的問題。

### 8-1 架構

```
           ┌──────────── Auto Scaling Group（1～3 台）────────────┐
學生 ──▶ ALB ──▶ EC2 ─┐                                            │
           │    EC2 ─┼──▶ EFS（共用的 CSV，/mnt/efs/data）         │
           │    EC2 ─┘                                            │
           └──────────────────────────────────────────────────────┘
學生 ──────────────── 預簽網址直傳 ───────────────▶ S3（作業檔案）
```

### 8-2 步驟

1. **EFS**：搜尋 EFS → 建立檔案系統 → VPC 用預設 → 建立。記下檔案系統 ID（`fs-` 開頭）。
   - 到 EFS 的「網路」分頁，找到它用的安全群組，加一條傳入規則：類型 **NFS（2049）**，來源 `campus-server-sg`
2. **啟動範本**：EC2 → 啟動範本 → 建立。AMI、類型、金鑰、安全群組、LabInstanceProfile 都跟第 4 步一樣；使用者資料改用 **`deploy/userdata.sh`**（多台版），把最上面 4 個變數改掉：
   - `BUCKET`：bucket 名稱
   - `EFS_ID`：剛剛的 `fs-xxxx`
   - `TOKEN_SECRET`：**每台必須一樣**，隨便打 40 個英文數字
   - `TEACHER_CODE`：教師註冊碼（留空代表不能註冊老師，怎麼取見 [4-6](#4-6-教師註冊碼)）
3. **目標群組**：EC2 → 目標群組 → 建立。類型「執行個體」、協定 HTTP、連接埠 **8080**、健康檢查路徑 **`/health`**。先不用加執行個體
4. **ALB**：EC2 → 負載平衡器 → 建立 Application Load Balancer。面向網際網路、至少選 2 個可用區域、建立一個新安全群組允許 HTTP 80 從 0.0.0.0/0 進來；監聽 HTTP:80 轉發到剛剛的目標群組
   - 回 `campus-server-sg`，把 8080 的來源改成 ALB 的安全群組（這樣只能透過 ALB 連，更安全）
5. **Auto Scaling 群組**：用剛剛的啟動範本，附加到剛剛的目標群組，健康檢查類型勾 ELB。容量：所需 1、最小 1、最大 3。擴展政策選「目標追蹤」、指標「平均 CPU 使用率」、目標值 **50**
6. **建立測試帳號**（只要做一次，因為 EFS 是共用的）：等第一台機器開好，Instance Connect 連進去：

```bash
sudo java -Dfile.encoding=UTF-8 -cp /opt/campus-submit/campus-submit.jar homework.tools.SeedData --data-dir /mnt/efs/data --students 300
```

7. **測試**：瀏覽器打開 `http://ALB的DNS名稱/health` 看到 OK。壓力測試機改連 ALB：

```bash
./run-loadtest.sh http://ALB的DNS名稱 s3-asg
```

建議連跑 2～3 輪，讓 CPU 維持高一段時間，Auto Scaling 才會加機器（約 3～5 分鐘才會反應）。

📸 **截圖 13**：Auto Scaling 群組的「活動」分頁，看得到「Launching a new EC2 instance」
📸 **截圖 14**：目標群組裡有 2～3 台 healthy 的機器

> Learner Lab 同時能開的 EC2 數量和類型有上限（通常最多 9 台、只能用 large 以下的類型，以你 Lab 裡的 Readme 為準）。ASG 最大值設 3 就很安全。

---

## 9. 收尾：關機省額度

Learner Lab 有額度上限（通常 50 或 100 美元），用完整個 Lab 就不能用了。

- **每次做完**：按 Learner Lab 的 **End Lab**，EC2 會自動停止（不會刪除），下次 Start Lab 再開
- **全部做完、證據都拿到後**：
  - 終止 `campus-loadgen`
  - 如果有做選配：ASG 的容量全部改 0 → 刪除 ASG、ALB、目標群組、EFS
  - S3 的 `submissions/ALOAD/` 資料夾可以刪掉（測試檔案，做法見 6-8 節）
- 停止再開機後 **公有 IP 會變**，記得用新的 IP

> 注意：`userdata-single.sh` 的 TOKEN_SECRET 每次開機會重新產生，所以 EC2 重開機後大家要重新登入，這是正常的。

---

## 10. 常見問題

| 症狀 | 原因與解法 |
|---|---|
| `/health` 打不開 | ① 等 3 分鐘再試（還在安裝）② 安全群組沒開 8080 ③ 網址要用 `http://` 不是 `https://` ④ 連進 EC2 看 `sudo cat /var/log/campus-setup.log` |
| log 出現「無法存取 S3 bucket」 | ① 啟動時沒選 LabInstanceProfile：執行個體 → 動作 → 安全 → 修改 IAM 角色 → 選 LabInstanceProfile，再 `sudo systemctl restart campus-submit` ② bucket 名稱打錯 ③ bucket 不在 us-east-1 |
| setup.log 出現 `aws s3 cp` 失敗 | jar 沒有上傳到 `app/campus-submit.jar`，或 bucket 名稱打錯 |
| 壓力測試「登入成功 0」 | ① 伺服器網址錯 ② 測試帳號沒建：`ls /opt/campus-submit/data` 看有沒有 users.csv，或手動跑一次 SeedData |
| 壓力測試出現很多「逾時」 | 伺服器撐不住了，這就是你要找的上限，照實記錄。也可以換大一點的機型比較 |
| 300 人那組「登入失敗」剛好 100 個 | 伺服器是用舊版 User Data 開的，只建了 200 個帳號。在伺服器執行 `sudo java -Dfile.encoding=UTF-8 -cp /opt/campus-submit/campus-submit.jar homework.tools.SeedData --data-dir /opt/campus-submit/data --students 300`，再 `sudo systemctl restart campus-submit` |
| 壓力測試「申請網址：已截止」 | 測試作業 3 天後截止。重新跑一次 SeedData 會把截止時間往後延 |
| 在自己電腦跑 `run-server.bat`（S3 模式）失敗 | Learner Lab 的臨時憑證約 4 小時過期。到 Learner Lab → AWS Details → AWS CLI → Show，複製內容貼到 `C:\Users\你的名字\.aws\credentials` |
| 主控台上傳檔案到 bucket 被拒絕 | bucket policy 只允許 `submissions/`、`app/`、`results/` 三個資料夾，請放進這三個資料夾 |
| 本機模式跑 300 人時大量失敗、log 出現 `No space left on device` | EC2 硬碟滿了。照 6-8 節清檔，`df -h /` 確認空間回來再重跑 |
| 中文變亂碼 | 終端機先執行 `chcp 65001` 再跑 |

---

## 11. 交給組員的資料清單

| # | 東西 | 用在報告哪裡 |
|---|---|---|
| 1 | 架構圖（第 0 節的流程圖 + 第 8 節的架構圖，可以用 draw.io 重畫） | C3 證據 |
| 2 | 截圖 1～3：S3 封鎖公開存取、bucket policy、根目錄上傳被拒 | G4、F1 |
| 3 | 截圖 4～5：安全群組、EC2 用 LabRole | G4 |
| 4 | 截圖 6：作業檔案出現在 S3 | F1 |
| 5 | `loadtest-results.csv` + 第 6-6 節的數據表 | E3、C3 |
| 6 | 截圖 7～9：CloudWatch NetworkIn 和 CPU 對比 | E3 |
| 6b | 截圖 15～16：300 人 × 10 MB 壓力極限（CloudWatch + 結果表） | E3、C4 |
| 7 | 截圖 10～11：越權測試結果表 | G4、C3 |
| 8 | `deploy/bucket-policy.json`、`deploy/iam-policies.json`、`deploy/userdata-single.sh` | C3「關鍵設定」 |
| 9 | 第 6-7 節「預告的現象」對照你量到的結果 | C4 取捨 |
| 10 | （選配）截圖 13～14：Auto Scaling 自動加機器 | E3 |

**取捨段落可以直接用的三組對比：**

- **直傳 S3 vs 經過伺服器**：犧牲「伺服器在檔案進來時就檢查內容」（例如掃毒、檢查是不是 zip），換來伺服器不用扛檔案流量。我們用「確認步驟再檢查大小」補回一部分。
- **CSV vs 資料庫**：CSV 簡單、不用額外費用、方便老師直接打開看，代價是一次只能一個人寫，尖峰時會排隊。
- **PBKDF2 60 萬次 vs 登入速度**：密碼外洩時很難被破解，代價是尖峰時登入會慢。
