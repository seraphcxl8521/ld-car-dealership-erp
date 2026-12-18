#!/usr/bin/env bash
set -Eeuo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
COMPOSE_FILE="${COMPOSE_FILE:-${SCRIPT_DIR}/../docker-compose.yml}"
ENV_FILE="${ENV_FILE:-${SCRIPT_DIR}/../.env}"
WORK_DIR="${WORK_DIR:-/var/tmp/erp-audit-archive}"

if [[ -f "${ENV_FILE}" ]]; then
  set -a
  # shellcheck disable=SC1090
  source "${ENV_FILE}"
  set +a
fi

MYSQL_DATABASE="${MYSQL_DATABASE:-erp}"
MYSQL_ROOT_PASSWORD="${MYSQL_ROOT_PASSWORD:-}"
OSS_ENDPOINT="${OSS_ENDPOINT:-}"
OSS_AUDIT_BUCKET="${OSS_AUDIT_BUCKET:-}"
OSS_AUDIT_PREFIX="${OSS_AUDIT_PREFIX:-sys_audit_log}"
OSSUTIL_BIN="${OSSUTIL_BIN:-ossutil}"
ALERT_WEBHOOK_URL="${ALERT_WEBHOOK_URL:-}"

json_escape() {
  printf '%s' "$1" \
    | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g' -e 's/\t/\\t/g' \
    | awk 'BEGIN { ORS = "" } NR > 1 { printf "\\n" } { printf "%s", $0 }'
}

alert_failure() {
  local exit_code=$?
  local line="$1"
  trap - ERR
  local message="【ERP审计归档失败】$(hostname) $(date '+%F %T') line=${line} exit=${exit_code}"
  echo "${message}" >&2
  if [[ -n "${ALERT_WEBHOOK_URL}" ]]; then
    local payload
    payload=$(printf '{"msgtype":"text","text":{"content":"%s"}}' "$(json_escape "${message}")")
    curl -fsS --max-time 5 -H 'Content-Type: application/json' -d "${payload}" "${ALERT_WEBHOOK_URL}" >/dev/null || true
  fi
  exit "${exit_code}"
}

compute_previous_month() {
  local year month
  year="$(date +%Y)"
  month=$((10#$(date +%m)))
  if (( month == 1 )); then
    printf '%04d-12' "$((year - 1))"
  else
    printf '%04d-%02d' "${year}" "$((month - 1))"
  fi
}

TARGET_MONTH="${1:-$(compute_previous_month)}"
if [[ ! "${TARGET_MONTH}" =~ ^[0-9]{4}-(0[1-9]|1[0-2])$ ]]; then
  echo "Invalid month '${TARGET_MONTH}'. Expected YYYY-MM." >&2
  exit 2
fi

trap 'alert_failure "${LINENO}"' ERR

require_var() {
  local name="$1"
  if [[ -z "${!name:-}" ]]; then
    echo "Missing required environment variable: ${name}" >&2
    return 1
  fi
}

require_var MYSQL_ROOT_PASSWORD
require_var OSS_ENDPOINT
require_var OSS_AUDIT_BUCKET
require_var OSS_AUDIT_PREFIX

if ! command -v "${OSSUTIL_BIN}" >/dev/null 2>&1; then
  echo "ossutil not found: ${OSSUTIL_BIN}" >&2
  exit 1
fi

mkdir -p "${WORK_DIR}"

container_exec() {
  docker compose -f "${COMPOSE_FILE}" exec -T \
    -e "MYSQL_PWD=${MYSQL_ROOT_PASSWORD}" \
    mysql "$@"
}

mysql_query() {
  container_exec mysql -uroot --default-character-set=utf8mb4 "$@"
}

YEAR="${TARGET_MONTH%-*}"
MONTH_NUM="$((10#${TARGET_MONTH#*-}))"
if (( MONTH_NUM == 12 )); then
  NEXT_MONTH="$(printf '%04d-01' "$((YEAR + 1))")"
else
  NEXT_MONTH="$(printf '%04d-%02d' "${YEAR}" "$((MONTH_NUM + 1))")"
fi
PARTITION_NAME="p${TARGET_MONTH//-/}"

DATA_FILE="${TARGET_MONTH}-sys_audit_log.tsv.gz"
CHECKSUM_FILE="${DATA_FILE}.sha256"
OBJECT_PREFIX="${OSS_AUDIT_PREFIX}/${TARGET_MONTH}"

partition_exists="$(mysql_query -Nse "SELECT COUNT(*) FROM information_schema.PARTITIONS WHERE TABLE_SCHEMA='${MYSQL_DATABASE}' AND TABLE_NAME='sys_audit_log' AND PARTITION_NAME='${PARTITION_NAME}'")"
if [[ "${partition_exists}" == "1" ]]; then
  SELECT_SQL="SELECT * FROM sys_audit_log PARTITION (${PARTITION_NAME})"
else
  echo "[audit] Partition ${PARTITION_NAME} not found; exporting by created_at range for ${TARGET_MONTH}." >&2
  SELECT_SQL="SELECT * FROM sys_audit_log WHERE created_at >= '${TARGET_MONTH}-01 00:00:00' AND created_at < '${NEXT_MONTH}-01 00:00:00'"
fi

mysql_query --batch --raw -e "${SELECT_SQL}" | gzip -c > "${WORK_DIR}/${DATA_FILE}"
(
  cd "${WORK_DIR}"
  sha256sum "${DATA_FILE}" > "${CHECKSUM_FILE}"
  sha256sum -c "${CHECKSUM_FILE}"
)

"${OSSUTIL_BIN}" cp -f "${WORK_DIR}/${DATA_FILE}" "oss://${OSS_AUDIT_BUCKET}/${OBJECT_PREFIX}/${DATA_FILE}" --endpoint "${OSS_ENDPOINT}"
"${OSSUTIL_BIN}" cp -f "${WORK_DIR}/${CHECKSUM_FILE}" "oss://${OSS_AUDIT_BUCKET}/${OBJECT_PREFIX}/${CHECKSUM_FILE}" --endpoint "${OSS_ENDPOINT}"

echo "[audit] Archived ${TARGET_MONTH} to oss://${OSS_AUDIT_BUCKET}/${OBJECT_PREFIX}/"
echo "[audit] After verification, drop expired audit partitions separately; this script never deletes data."
