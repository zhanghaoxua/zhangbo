#!/usr/bin/env bash
# ============================================================
# 高校学生课程作业提交批改系统（增强版）— 服务器启动/停止脚本
# 用法：./deploy/start.sh start | stop | restart | status
# 配置：复制 env.conf.example 为 deploy/env.conf 后按需修改
# ============================================================
set -u

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
BASE_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
CONF_FILE="$SCRIPT_DIR/env.conf"
PID_FILE="$SCRIPT_DIR/app.pid"
LOG_DIR="$SCRIPT_DIR/logs"
LOG_FILE="$LOG_DIR/app.log"

# ---------- 载入配置（env.conf 中的值会覆盖下面的默认值） ----------
if [ -f "$CONF_FILE" ]; then
    set -a
    . "$CONF_FILE"
    set +a
fi

DB_HOST="${DB_HOST:-127.0.0.1}"
DB_PORT="${DB_PORT:-3306}"
DB_NAME="${DB_NAME:-course_homework_enhanced}"
DB_USERNAME="${DB_USERNAME:-root}"
DB_PASSWORD="${DB_PASSWORD:-}"
SERVER_PORT="${SERVER_PORT:-9092}"
UPLOAD_DIR="${UPLOAD_DIR:-./data/uploads}"
AI_API_KEY="${AI_API_KEY:-}"
AI_BASE_URL="${AI_BASE_URL:-https://api.deepseek.com/chat/completions}"
AI_MODEL="${AI_MODEL:-deepseek-chat}"
AI_TIMEOUT_MS="${AI_TIMEOUT_MS:-15000}"
JAVA_BIN="${JAVA_BIN:-java}"
JAR_FILE="${JAR_FILE:-$BASE_DIR/app.jar}"
JAVA_OPTS="${JAVA_OPTS:--Xms256m -Xmx768m}"

export DB_HOST DB_PORT DB_NAME DB_USERNAME DB_PASSWORD SERVER_PORT UPLOAD_DIR
export AI_API_KEY AI_BASE_URL AI_MODEL AI_TIMEOUT_MS

mkdir -p "$LOG_DIR" "$UPLOAD_DIR" 2>/dev/null || true

is_running() {
    [ -f "$PID_FILE" ] || return 1
    local pid
    pid="$(cat "$PID_FILE" 2>/dev/null)"
    [ -n "$pid" ] || return 1
    kill -0 "$pid" 2>/dev/null
}

do_start() {
    if is_running; then
        echo "已在运行，PID=$(cat "$PID_FILE")。如需重启请用 restart。"
        return 0
    fi
    if ! command -v "$JAVA_BIN" >/dev/null 2>&1; then
        echo "错误：找不到 Java（JAVA_BIN=$JAVA_BIN），请先安装 JDK 8 或在 env.conf 中指定绝对路径。"
        return 1
    fi
    if [ ! -f "$JAR_FILE" ]; then
        echo "错误：找不到 $JAR_FILE"
        echo "请把打包产物放到该路径，或在 env.conf 中设置 JAR_FILE。"
        return 1
    fi
    echo "启动应用：端口 $SERVER_PORT，数据库 $DB_HOST:$DB_PORT/$DB_NAME"
    echo "日志：$LOG_FILE"
    nohup "$JAVA_BIN" $JAVA_OPTS -jar "$JAR_FILE" >> "$LOG_FILE" 2>&1 &
    echo $! > "$PID_FILE"
    local pid; pid="$(cat "$PID_FILE")"
    echo "已发起启动，PID=$pid，等待就绪（最多 60 秒）..."
    local i
    for i in $(seq 1 30); do
        if ! kill -0 "$pid" 2>/dev/null; then
            echo "启动失败：进程已退出，请查看 $LOG_FILE"
            rm -f "$PID_FILE"
            return 1
        fi
        if command -v curl >/dev/null 2>&1; then
            local code
            code="$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:$SERVER_PORT/login.html" --max-time 2 2>/dev/null)"
            if [ "$code" = "200" ]; then
                echo "启动成功：http://127.0.0.1:$SERVER_PORT/  (PID=$pid)"
                return 0
            fi
        else
            sleep 8
            echo "已启动（未安装 curl，跳过就绪探测），请查看 $LOG_FILE"
            return 0
        fi
        sleep 2
    done
    echo "等待超时，进程仍在运行，请查看 $LOG_FILE"
    return 1
}

do_stop() {
    if ! is_running; then
        echo "未在运行，清理残留 PID 文件。"
        rm -f "$PID_FILE"
        return 0
    fi
    local pid; pid="$(cat "$PID_FILE")"
    echo "停止应用 PID=$pid ..."
    kill "$pid" 2>/dev/null
    local i
    for i in $(seq 1 10); do
        if ! kill -0 "$pid" 2>/dev/null; then break; fi
        sleep 1
    done
    if kill -0 "$pid" 2>/dev/null; then
        echo "正常退出未响应，强制结束。"
        kill -9 "$pid" 2>/dev/null
    fi
    rm -f "$PID_FILE"
    echo "已停止。"
}

do_status() {
    if is_running; then
        echo "运行中，PID=$(cat "$PID_FILE")，端口 $SERVER_PORT"
    else
        echo "未运行。"
    fi
    if command -v curl >/dev/null 2>&1; then
        local code
        code="$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:$SERVER_PORT/login.html" --max-time 3 2>/dev/null)"
        echo "登录页探测：HTTP ${code:-无响应}"
    fi
    if [ -f "$LOG_FILE" ]; then
        echo "---- 日志末尾 10 行 ----"
        tail -10 "$LOG_FILE"
    fi
}

case "${1:-start}" in
    start)   do_start ;;
    stop)    do_stop ;;
    restart) do_stop; do_start ;;
    status)  do_status ;;
    *) echo "用法：$0 start | stop | restart | status"; exit 1 ;;
esac
