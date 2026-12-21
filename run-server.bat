@echo off
REM Start the backend server. Files are stored in AWS S3 (default mode).
REM Needs: S3_BUCKET (bucket name) and valid AWS credentials in %USERPROFILE%\.aws\credentials
REM For local development without AWS, use run-server-local.bat instead.
cd /d "%~dp0"
if not exist target\campus-submit.jar (
  echo target\campus-submit.jar not found. Please run: mvn package
  pause
  exit /b 1
)
if "%S3_BUCKET%"=="" set /p S3_BUCKET=Enter your S3 bucket name: 
if "%AWS_REGION%"=="" set AWS_REGION=us-east-1
set STORAGE=s3
java -Dfile.encoding=UTF-8 -cp target\campus-submit.jar homework.server.ServerMain
pause
