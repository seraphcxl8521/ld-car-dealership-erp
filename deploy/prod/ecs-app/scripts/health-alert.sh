#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
COMPOSE_FILE="${COMPOSE_FILE:-${SCRIPT_DIR}/../docker-compose.yml}"
ENV_FILE="${ENV_FILE:-${SCRIPT_DIR}/../.env}"

if [[ -f "${ENV_FILE}" ]]; then
  set -a
  # shellcheck disable=SC1090
  source "${ENV_FILE}"
  set +a
fi

DISK_WARN_PERCENT="${DISK_WARN_PERCENT:-80}"
ALERT_WEBHOOK_URL="${ALERT_WEBHOOK_URL:-}"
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

for service in erp-backend erp-web; do
  if ! is_running "${service}"; then
    ALERTS+=("容器未运行: ${service}")
  fi
done

if is_running "erp-backend"; then
  if ! compose exec -T erp-backend wget -qO- http://127.0.0.1:8080/actuator/health/readiness 2>/dev/null | grep -q '"status":"UP"'; then
    ALERTS+=("erp-backend readiness 非 UP")
  fi
fi

while read -r usage mount_point; do
  [[ "${usage}" =~ ^[0-9]+$ ]] || continue
  if (( usage >= DISK_WARN_PERCENT )); then
    ALERTS+=("磁盘水位过高: ${mount_point} ${usage}% >= ${DISK_WARN_PERCENT}%")
  fi
done < <(df -P / /data 2>/dev/null | awk 'NR > 1 { gsub("%", "", $5); print $5, $6 }')

if (( ${#ALERTS[@]} > 0 )); then
  message="【ERP应用节点告警】${NODE_NAME}"
  for alert in "${ALERTS[@]}"; do
    message+=$'\n'"- ${alert}"
  done
  send_alert "${message}"
  exit 1
fi

echo "ECS-App health check passed on ${NODE_NAME}."
