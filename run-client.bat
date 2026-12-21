@echo off
REM Start the Swing client. Default server: http://localhost:8080
cd /d "%~dp0"
if not exist target\campus-submit.jar (
  echo target\campus-submit.jar not found. Please run: mvn package
  pause
  exit /b 1
)
java -Dfile.encoding=UTF-8 -jar target\campus-submit.jar %1
if errorlevel 1 pause
