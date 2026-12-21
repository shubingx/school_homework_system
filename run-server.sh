#!/bin/sh
# 啟動後端（預設把作業檔案存到 AWS S3）
# 需要：環境變數 S3_BUCKET，以及有效的 AWS 憑證（~/.aws/credentials）
# 沒有 AWS、只想在自己電腦開發：改用 ./run-server-local.sh
if [ -z "$S3_BUCKET" ]; then
  printf "請輸入 S3 bucket 名稱: "
  read S3_BUCKET
fi
STORAGE=s3 S3_BUCKET="$S3_BUCKET" AWS_REGION="${AWS_REGION:-us-east-1}" \
  java -cp target/campus-submit.jar homework.server.ServerMain
