@echo off
REM Create load-test accounts (LT0001...) in data-loadtest (your real data folder is NOT touched).
REM Usage: tools\seed-testdata.bat [number of students, default 300]
REM        tools\seed-testdata.bat clean   (remove all test data)
cd /d "%~dp0.."
if not exist target\campus-submit.jar (
  echo target\campus-submit.jar not found. Please run: mvn package
  pause
  exit /b 1
)
if /i "%1"=="clean" goto clean
set N=%1
if "%N%"=="" set N=300
java -Dfile.encoding=UTF-8 -cp target\campus-submit.jar homework.tools.SeedData --data-dir data-loadtest --students %N%
pause
exit /b 0

:clean
java -Dfile.encoding=UTF-8 -cp target\campus-submit.jar homework.tools.SeedData --data-dir data-loadtest --clean
pause
