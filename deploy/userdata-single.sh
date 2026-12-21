#!/bin/bash
# EC2 User Data（Amazon Linux 2023）── 第一階段：單台 EC2、CSV 放在本機硬碟
# 啟動 EC2 時：IAM 執行個體設定檔選 LabInstanceProfile，把這整份貼到「進階詳細資訊 → 使用者資料」。
# 必改 BUCKET；TEACHER_CODE 建議填（不填就不能註冊老師帳號），其他可以不動。
BUCKET=你的-bucket-名稱       # 放 jar 與作業附件的 S3 bucket（必改）
TEACHER_CODE=                  # 教師註冊碼；留空代表不開放老師註冊
SEED_STUDENTS=500              # 自動建立幾個壓力測試帳號（LT0001…LT0500，壓力極限那組要 500 個）；0 代表不建立
REGION=us-east-1

set -e
exec > >(tee /var/log/campus-setup.log) 2>&1   # 安裝過程記錄在 /var/log/campus-setup.log，出錯時可以查
dnf install -y java-17-amazon-corretto-headless

APP=/opt/campus-submit
mkdir -p $APP/data
aws s3 cp s3://${BUCKET}/app/campus-submit.jar $APP/campus-submit.jar

# 單台機器：每次開機隨機產生密鑰即可（重開機使用者要重新登入）
TOKEN_SECRET=$(openssl rand -hex 32)

# 建立壓力測試帳號（直接寫進 CSV）
if [ "$SEED_STUDENTS" -gt 0 ]; then
  APP_TIMEZONE=Asia/Taipei java -Dfile.encoding=UTF-8 -cp $APP/campus-submit.jar \
    homework.tools.SeedData --data-dir $APP/data --students $SEED_STUDENTS
fi

cat > /etc/systemd/system/campus-submit.service <<SERVICE
[Unit]
Description=Campus Homework Submission Backend
After=network-online.target

[Service]
Environment=PORT=8080
Environment=DATA_DIR=$APP/data
Environment=STORAGE=s3
Environment=S3_BUCKET=${BUCKET}
Environment=AWS_REGION=${REGION}
Environment=TOKEN_SECRET=${TOKEN_SECRET}
Environment=TEACHER_CODE=${TEACHER_CODE}
Environment=APP_TIMEZONE=Asia/Taipei
ExecStart=/usr/bin/java -Dfile.encoding=UTF-8 -cp $APP/campus-submit.jar homework.server.ServerMain
Restart=always

[Install]
WantedBy=multi-user.target
SERVICE

# 小工具：sudo campus-mode local / s3，切換「本機儲存」與「S3」來做比較測試
cat > /usr/local/bin/campus-mode <<'MODE'
#!/bin/bash
if [ "$1" != "local" ] && [ "$1" != "s3" ]; then
  echo "用法: sudo campus-mode local   或   sudo campus-mode s3"
  grep STORAGE= /etc/systemd/system/campus-submit.service
  exit 1
fi
sed -i "s/^Environment=STORAGE=.*/Environment=STORAGE=$1/" /etc/systemd/system/campus-submit.service
systemctl daemon-reload
systemctl restart campus-submit
sleep 3
echo "已切換為 STORAGE=$1"
journalctl -u campus-submit -n 5 --no-pager
MODE
chmod +x /usr/local/bin/campus-mode

systemctl daemon-reload
systemctl enable --now campus-submit
echo "安裝完成"
