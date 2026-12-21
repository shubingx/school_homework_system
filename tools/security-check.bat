@echo off
REM Permission test (G4): sends requests that MUST be rejected and prints a result table.
REM Run tools\seed-testdata.bat first (on EC2 the test accounts are created by user data).
cd /d "%~dp0.."
if not exist target\campus-submit.jar (
  echo target\campus-submit.jar not found. Please run: mvn package
  pause
  exit /b 1
)
set SERVER=
set /p SERVER=Server URL [http://localhost:8080]: 
if "%SERVER%"=="" set SERVER=http://localhost:8080
java -Dfile.encoding=UTF-8 -cp target\campus-submit.jar homework.tools.SecurityCheck --server %SERVER% %1
pause
