@echo off
REM Start the backend server in LOCAL mode (development only, no AWS needed).
REM Uploaded files are stored in data\storage instead of S3.
cd /d "%~dp0"
if not exist target\campus-submit.jar (
  echo target\campus-submit.jar not found. Please run: mvn package
  pause
  exit /b 1
)
set STORAGE=local
java -Dfile.encoding=UTF-8 -cp target\campus-submit.jar homework.server.ServerMain
pause
