#!/usr/bin/env bash
set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
COMPOSE_FILE="${COMPOSE_FILE:-${SCRIPT_DIR}/../docker-compose.yml}"
ENV_FILE="${ENV_FILE:-${SCRIPT_DIR}/../.env}"

if [[ -f "${ENV_FILE}" ]]; then
  set -a
  # shellcheck disable=SC1090
  source "${ENV_FILE}"
  set +a
fi

MYSQL_ROOT_PASSWORD="${MYSQL_ROOT_PASSWORD:-}"
REDIS_PASSWORD="${REDIS_PASSWORD:-}"
BACKUP_STATE_DIR="${BACKUP_STATE_DIR:-/var/lib/erp-backup}"
ALERT_WEBHOOK_URL="${ALERT_WEBHOOK_URL:-}"
DISK_WARN_PERCENT="${DISK_WARN_PERCENT:-80}"
MYSQL_CONN_WARN_PERCENT="${MYSQL_CONN_WARN_PERCENT:-80}"
REDIS_MEMORY_WARN_PERCENT="${REDIS_MEMORY_WARN_PERCENT:-80}"
BACKUP_FULL_MAX_AGE_HOURS="${BACKUP_FULL_MAX_AGE_HOURS:-26}"
BACKUP_BINLOG_MAX_AGE_MINUTES="${BACKUP_BINLOG_MAX_AGE_MINUTES:-15}"

NODE_NAME="$(hostname)"
ALERTS=()

json_escape() {
  printf '%s' "$1" \
    | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g' -e 's/\t/\\t/g' \
    | awk 'BEGIN { ORS = "" } NR > 1 { printf "\\n" } { printf "%s", $0 }'
}

send_alert() {
  local message="$1"
  echo "${message}" >&2
  if [[ -z "${ALERT_WEBHOOK_URL}" ]]; then
    echo "ALERT_WEBHOOK_URL is not configured; alert was not pushed." >&2
    return 0
  fi
  local payload
  payload=$(printf '{"msgtype":"text","text":{"content":"%s"}}' "$(json_escape "${message}")")
  if ! curl -fsS --max-time 5 -H 'Content-Type: application/json' -d "${payload}" "${ALERT_WEBHOOK_URL}" >/dev/null; then
    echo "Failed to push alert to ALERT_WEBHOOK_URL." >&2
  fi
}

compose() {
  docker compose -f "${COMPOSE_FILE}" "$@"
}

is_running() {
  local service="$1"
  compose ps --status running --services 2>/dev/null | grep -qx "${service}"
}

for service in mysql redis; do
  if ! is_running "${service}"; then
    ALERTS+=("容器未运行: ${service}")
  fi
done

if is_running "mysql"; then
  if ! compose exec -T -e "MYSQL_PWD=${MYSQL_ROOT_PASSWORD}" mysql mysqladmin ping -h 127.0.0.1 -uroot --silent >/dev/null 2>&1; then
    ALERTS+=("MySQL 存活检查失败")
  else
    threads_connected=$(compose exec -T -e "MYSQL_PWD=${MYSQL_ROOT_PASSWORD}" mysql mysql -uroot -Nse "SHOW STATUS LIKE 'Threads_connected'" 2>/dev/null | awk '{print $2}' || true)
    max_connections=$(compose exec -T -e "MYSQL_PWD=${MYSQL_ROOT_PASSWORD}" mysql mysql -uroot -Nse "SHOW VARIABLES LIKE 'max_connections'" 2>/dev/null | awk '{print $2}' || true)
    if [[ -z "${threads_connected}" || -z "${max_connections}" ]]; then
      ALERTS+=("MySQL 连接数查询失败")
    elif (( max_connections > 0 )); then
      conn_percent=$(( threads_connected * 100 / max_connections ))
      if (( conn_percent >= MYSQL_CONN_WARN_PERCENT )); then
        ALERTS+=("MySQL 连接数水位过高: ${threads_connected}/${max_connections} (${conn_percent}%)")
      fi
    fi
  fi
fi

if is_running "redis"; then
  if ! compose exec -T -e "REDISCLI_AUTH=${REDIS_PASSWORD}" redis redis-cli ping 2>/dev/null | grep -q PONG; then
    ALERTS+=("Redis 存活检查失败")
  else
    redis_info=$(compose exec -T -e "REDISCLI_AUTH=${REDIS_PASSWORD}" redis redis-cli INFO memory 2>/dev/null || true)
    used_memory=$(awk -F: '/^used_memory:/ { gsub("\r", "", $2); print $2 }' <<<"${redis_info}")
    maxmemory=$(awk -F: '/^maxmemory:/ { gsub("\r", "", $2); print $2 }' <<<"${redis_info}")
    if [[ -z "${used_memory}" || -z "${maxmemory}" ]]; then
      ALERTS+=("Redis 内存信息读取失败")
    elif (( maxmemory == 0 )); then
      ALERTS+=("Redis 未配置 maxmemory")
    else
      redis_percent=$(( used_memory * 100 / maxmemory ))
      if (( redis_percent >= REDIS_MEMORY_WARN_PERCENT )); then
        ALERTS+=("Redis 内存使用率过高: ${redis_percent}%")
      fi
    fi
  fi
fi

while read -r usage mount_point; do
  [[ "${usage}" =~ ^[0-9]+$ ]] || continue
  if (( usage >= DISK_WARN_PERCENT )); then
    ALERTS+=("磁盘水位过高: ${mount_point} ${usage}% >= ${DISK_WARN_PERCENT}%")
  fi
done < <(df -P / /data 2>/dev/null | awk 'NR > 1 { gsub("%", "", $5); print $5, $6 }')

now_epoch="$(date +%s)"
check_freshness() {
  local label="$1"
  local marker="$2"
  local max_age_seconds="$3"
  if [[ ! -f "${marker}" ]]; then
    ALERTS+=("备份状态文件缺失: ${label} (${marker})")
    return
  fi
  local last_epoch
  last_epoch="$(cat "${marker}" 2>/dev/null || true)"
  if [[ ! "${last_epoch}" =~ ^[0-9]+$ ]]; then
    ALERTS+=("备份状态文件无效: ${label}")
    return
  fi
  local age=$(( now_epoch - last_epoch ))
  if (( age > max_age_seconds )); then
    ALERTS+=("备份过期: ${label} 已 ${age} 秒未成功 (阈值 ${max_age_seconds}s)")
  fi
}

check_freshness "MySQL 全量备份" "${BACKUP_STATE_DIR}/last_full_success" $(( BACKUP_FULL_MAX_AGE_HOURS * 3600 ))
check_freshness "MySQL Binlog 同步" "${BACKUP_STATE_DIR}/last_binlog_success" $(( BACKUP_BINLOG_MAX_AGE_MINUTES * 60 ))

if (( ${#ALERTS[@]} == 0 )); then
  echo "ECS-Data health check passed on ${NODE_NAME}."
  exit 0
fi

message="【ERP数据节点告警】${NODE_NAME}"
for alert in "${ALERTS[@]}"; do
  message+=$'\n'"- ${alert}"
done
send_alert "${message}"
exit 1
