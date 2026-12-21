#!/bin/sh
# 啟動後端（本機開發模式，不需要 AWS），作業檔案存在 data/storage/
STORAGE=local java -cp target/campus-submit.jar homework.server.ServerMain
