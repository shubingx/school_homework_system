@echo off
REM Load test: 50, 100 and 200 students submit at the same time,
REM then (optional) a stress-limit run: 500 students x 20 MB (about 10 GB in total).
REM Results are appended to loadtest-results.csv (open it with Excel).
cd /d "%~dp0.."
if not exist target\campus-submit.jar (
  echo target\campus-submit.jar not found. Please run: mvn package
  pause
  exit /b 1
)
set SERVER=
set /p SERVER=Server URL [http://localhost:8080]: 
if "%SERVER%"=="" set SERVER=http://localhost:8080
set LABEL=
set /p LABEL=Label for this test, e.g. local or s3 [test]: 
if "%LABEL%"=="" set LABEL=test
set SIZE=
set /p SIZE=File size in KB [1024]: 
if "%SIZE%"=="" set SIZE=1024
for %%N in (50 100 200) do (
  java -Dfile.encoding=UTF-8 -cp target\campus-submit.jar homework.client.LoadTest --server %SERVER% --users %%N --size-kb %SIZE% --label %LABEL% --raw raw-%LABEL%-%%N.csv
  timeout /t 10 /nobreak >nul
)
set RUN500=
set /p RUN500=Also run the stress limit, 500 students x 20 MB, needs about 10 GB of disk in local mode? [y/N]: 
if /i "%RUN500%"=="y" (
  java -Dfile.encoding=UTF-8 -cp target\campus-submit.jar homework.client.LoadTest --server %SERVER% --users 500 --size-kb 20480 --login-concurrency 50 --label %LABEL%-500x20MB --raw raw-%LABEL%-500x20MB.csv
)
echo.
echo Done. Summary: loadtest-results.csv   Details: raw-%LABEL%-*.csv
pause
