@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0.."

rem ===== Windows Server 启动脚本（前台运行，Ctrl+C 停止） =====
rem 可在此处直接修改配置，或先设好系统环境变量再运行
if "%DB_HOST%"=="" set DB_HOST=127.0.0.1
if "%DB_PORT%"=="" set DB_PORT=3308
if "%DB_NAME%"=="" set DB_NAME=course_homework_enhanced
if "%DB_USERNAME%"=="" set DB_USERNAME=root
if "%DB_PASSWORD%"=="" set DB_PASSWORD=
if "%SERVER_PORT%"=="" set SERVER_PORT=9092
if "%UPLOAD_DIR%"=="" set UPLOAD_DIR=./data/uploads
if "%JAVA_BIN%"=="" set JAVA_BIN=java
if "%JAVA_OPTS%"=="" set JAVA_OPTS=-Xms256m -Xmx768m
if "%JAR_FILE%"=="" set "JAR_FILE=%~dp0..\app.jar"

if not exist "%JAR_FILE%" (
  echo ERROR: jar not found: %JAR_FILE%
  echo Put the packaged jar at the project root, or set JAR_FILE.
  exit /b 1
)

echo Starting course homework system on port %SERVER_PORT% ...
echo DB: %DB_HOST%:%DB_PORT%/%DB_NAME%
echo Log output goes to this console. Ctrl+C to stop.
"%JAVA_BIN%" %JAVA_OPTS% -jar "%JAR_FILE%"
