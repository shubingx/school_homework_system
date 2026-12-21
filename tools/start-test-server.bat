@echo off
REM Start a TEST server that uses the data-loadtest folder (run tools\seed-testdata.bat first).
REM Usage: tools\start-test-server.bat local   (files saved on this PC, upload goes THROUGH the server)
REM        tools\start-test-server.bat s3      (files go DIRECTLY to S3, needs AWS credentials)
cd /d "%~dp0.."
if not exist target\campus-submit.jar (
  echo target\campus-submit.jar not found. Please run: mvn package
  pause
  exit /b 1
)
set MODE=%1
if "%MODE%"=="" set /p MODE=Storage mode, local or s3: 
if /i "%MODE%"=="s3" (
  if "%S3_BUCKET%"=="" set /p S3_BUCKET=Enter your S3 bucket name: 
)
if "%AWS_REGION%"=="" set AWS_REGION=us-east-1
set STORAGE=%MODE%
set DATA_DIR=data-loadtest
java -Dfile.encoding=UTF-8 -cp target\campus-submit.jar homework.server.ServerMain
pause
