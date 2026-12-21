#!/bin/bash
# EC2 Launch Template 的 User Data（Amazon Linux 2023）
# 使用前請改掉下面 5 個變數。EC2 的 IAM 執行個體設定檔請選 LabInstanceProfile。
BUCKET=你的-bucket-名稱            # 放 jar 與作業附件的 S3 bucket
EFS_ID=fs-xxxxxxxx                 # EFS 檔案系統 ID（存 CSV，讓多台 EC2 共用）
TOKEN_SECRET=請換成一串夠長的隨機字  # 每台 EC2 必須相同，建議 32 個字元以上
TEACHER_CODE=請換成教師註冊碼        # 老師註冊帳號時要輸入；留空代表不開放老師註冊
REGION=us-east-1

set -e
dnf install -y java-17-amazon-corretto-headless amazon-efs-utils

# 掛載 EFS
mkdir -p /mnt/efs
mount -t efs -o tls ${EFS_ID}:/ /mnt/efs
mkdir -p /mnt/efs/data

# 從 S3 下載程式
mkdir -p /opt/campus-submit
aws s3 cp s3://${BUCKET}/app/campus-submit.jar /opt/campus-submit/campus-submit.jar

# 建立 systemd 服務，開機自動啟動、當掉自動重啟
cat > /etc/systemd/system/campus-submit.service <<SERVICE
[Unit]
Description=Campus Homework Submission Backend
After=network-online.target remote-fs.target

[Service]
Environment=PORT=8080
Environment=DATA_DIR=/mnt/efs/data
Environment=STORAGE=s3
Environment=S3_BUCKET=${BUCKET}
Environment=AWS_REGION=${REGION}
Environment=TOKEN_SECRET=${TOKEN_SECRET}
Environment=TEACHER_CODE=${TEACHER_CODE}
Environment=TRUST_PROXY=true
Environment=APP_TIMEZONE=Asia/Taipei
ExecStart=/usr/bin/java -Dfile.encoding=UTF-8 -cp /opt/campus-submit/campus-submit.jar homework.server.ServerMain
Restart=always

[Install]
WantedBy=multi-user.target
SERVICE

systemctl daemon-reload
systemctl enable --now campus-submit
