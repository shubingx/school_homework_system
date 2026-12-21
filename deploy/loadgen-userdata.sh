#!/bin/bash
# EC2 User Data（Amazon Linux 2023）── 壓力測試機：專門用來「扮演很多學生」的另一台 EC2
# 為什麼不在自己電腦跑？家裡網路的上傳頻寬通常只有幾十 Mbps，200 人 × 1 MB 會先卡在你家網路，
# 量到的是你家網路而不是 AWS。測試機跟伺服器在同一個區域，量到的才是系統本身。
# IAM 執行個體設定檔選 LabInstanceProfile。只要改 BUCKET。
BUCKET=你的-bucket-名稱

set -e
dnf install -y java-17-amazon-corretto-headless
cd /home/ec2-user
aws s3 cp s3://${BUCKET}/app/campus-submit.jar campus-submit.jar

# 一鍵跑 50 / 100 / 200 人，最後再跑一組「300 人 × 10 MB」壓力極限：
#   ./run-loadtest.sh http://伺服器私有IP:8080 s3
# 重複跑第 2、3 次時不想再跑 300 人那組（一次傳 3 GB），最後加 nolimit：
#   ./run-loadtest.sh http://伺服器私有IP:8080 s3 1024 nolimit
cat > run-loadtest.sh <<'RUN'
#!/bin/bash
SERVER=${1:?用法: ./run-loadtest.sh http://伺服器IP:8080 標籤(例如 s3 或 local) [檔案KB，預設1024] [nolimit]}
LABEL=${2:-test}
SIZE=${3:-1024}
EXTRA=${4:-}
for N in 50 100 200; do
  java -Dfile.encoding=UTF-8 -cp campus-submit.jar homework.client.LoadTest \
    --server "$SERVER" --users $N --size-kb $SIZE --label "$LABEL" \
    --raw "raw-$LABEL-$N.csv"
  sleep 10
done

# 壓力極限：300 人同時交 10 MB，一次共約 3 GB，用來拉開本機模式和 S3 模式的差距
# 伺服器要先有 300 個測試帳號（userdata-single.sh 預設 SEED_STUDENTS=300）
# 登入分批（50 人一批）避免密碼雜湊排隊超過 60 秒逾時；繳交仍是 300 人同時起跑
if [ "$EXTRA" != "nolimit" ]; then
  echo "===== 壓力極限：300 人 × 10 MB ====="
  java -Dfile.encoding=UTF-8 -cp campus-submit.jar homework.client.LoadTest \
    --server "$SERVER" --users 300 --size-kb 10240 --login-concurrency 50 \
    --label "$LABEL-300x10MB" --raw "raw-$LABEL-300x10MB.csv"
fi
echo "結果都在 loadtest-results.csv，可以用下面指令傳到 S3 再從主控台下載："
echo "  aws s3 cp loadtest-results.csv s3://BUCKET/results/"
echo "跑過 300 人那組後記得清掉測試檔案（見教學第 6-8 節）。"
RUN
chmod +x run-loadtest.sh
chown ec2-user:ec2-user campus-submit.jar run-loadtest.sh
