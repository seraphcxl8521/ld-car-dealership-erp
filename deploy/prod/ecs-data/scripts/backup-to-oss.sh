#!/usr/bin/env bash
set -Eeuo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
COMPOSE_FILE="${COMPOSE_FILE:-${SCRIPT_DIR}/../docker-compose.yml}"
ENV_FILE="${ENV_FILE:-${SCRIPT_DIR}/../.env}"
BACKUP_STATE_DIR="${BACKUP_STATE_DIR:-/var/lib/erp-backup}"
WORK_DIR="${WORK_DIR:-/var/tmp/erp-mysql-backup}"
LOCK_FILE="${SCRIPT_DIR}/.backup.lock"

if [[ -f "${ENV_FILE}" ]]; then
  set -a
  # shellcheck disable=SC1090
  source "${ENV_FILE}"
  set +a
fi

MYSQL_DATABASE="${MYSQL_DATABASE:-erp}"
MYSQL_ROOT_PASSWORD="${MYSQL_ROOT_PASSWORD:-}"
OSS_ENDPOINT="${OSS_ENDPOINT:-}"
OSS_BACKUP_BUCKET="${OSS_BACKUP_BUCKET:-}"
OSS_BACKUP_PREFIX="${OSS_BACKUP_PREFIX:-mysql}"
OSSUTIL_BIN="${OSSUTIL_BIN:-ossutil}"
ALERT_WEBHOOK_URL="${ALERT_WEBHOOK_URL:-}"
BACKUP_MODE="${1:-}"

json_escape() {
  printf '%s' "$1" \
    | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g' -e 's/\t/\\t/g' \
    | awk 'BEGIN { ORS = "" } NR > 1 { printf "\\n" } { printf "%s", $0 }'
}

alert_failure() {
  local exit_code=$?
  local line="$1"
  trap - ERR
  local message="【ERP数据节点备份失败】$(hostname) $(date '+%F %T') mode=${BACKUP_MODE:-unknown} line=${line} exit=${exit_code}"
  echo "${message}" >&2
  if [[ -n "${ALERT_WEBHOOK_URL}" ]]; then
    local payload
    payload=$(printf '{"msgtype":"text","text":{"content":"%s"}}' "$(json_escape "${message}")")
    curl -fsS --max-time 5 -H 'Content-Type: application/json' -d "${payload}" "${ALERT_WEBHOOK_URL}" >/dev/null || true
  fi
  exit "${exit_code}"
}

trap 'alert_failure "${LINENO}"' ERR

case "${BACKUP_MODE}" in
  full|binlog) ;;
  *)
    echo "Usage: $0 {full|binlog}" >&2
    exit 2
    ;;
esac

require_var() {
  local name="$1"
  if [[ -z "${!name:-}" ]]; then
    echo "Missing required environment variable: ${name}" >&2
    return 1
  fi
}

require_var MYSQL_ROOT_PASSWORD
require_var OSS_ENDPOINT
require_var OSS_BACKUP_BUCKET
require_var OSS_BACKUP_PREFIX

if ! command -v "${OSSUTIL_BIN}" >/dev/null 2>&1; then
  echo "ossutil not found: ${OSSUTIL_BIN}" >&2
  exit 1
fi

mkdir -p "${BACKUP_STATE_DIR}" "${WORK_DIR}"

if command -v flock >/dev/null 2>&1; then
  exec 9>"${LOCK_FILE}"
  if ! flock -n 9; then
    echo "Another backup task is running; skipping."
    exit 0
  fi
fi

container_exec() {
  docker compose -f "${COMPOSE_FILE}" exec -T \
    -e "MYSQL_PWD=${MYSQL_ROOT_PASSWORD}" \
    mysql "$@"
}

mysql_query() {
  container_exec mysql -uroot --default-character-set=utf8mb4 "$@"
}

oss_upload() {
  local source_file="$1"
  local object_key="$2"
  # ossutil reads credentials from ~/.ossutilconfig or OSS_ACCESS_KEY_ID/SECRET.
  "${OSSUTIL_BIN}" cp -f "${source_file}" "oss://${OSS_BACKUP_BUCKET}/${object_key}" \
    --endpoint "${OSS_ENDPOINT}"
}

run_full_backup() {
  local timestamp file_name tmp_file checksum_file object_prefix
  timestamp="$(date +%Y%m%d-%H%M%S)"
  file_name="${MYSQL_DATABASE}-full-${timestamp}.sql.gz"
  tmp_file="${WORK_DIR}/${file_name}"
  checksum_file="${file_name}.sha256"
  object_prefix="${OSS_BACKUP_PREFIX}/full/$(date +%Y/%m/%d)"

  echo "[full] Dumping ${MYSQL_DATABASE} with mysqldump --single-transaction --source-data=2..."
  container_exec mysqldump \
    -uroot \
    --single-transaction \
    --source-data=2 \
    --routines \
    --triggers \
    --events \
    --databases "${MYSQL_DATABASE}" \
    | gzip -c > "${tmp_file}"

  (
    cd "${WORK_DIR}"
    sha256sum "${file_name}" > "${checksum_file}"
    sha256sum -c "${checksum_file}"
  )

  oss_upload "${tmp_file}" "${object_prefix}/${file_name}"
  oss_upload "${WORK_DIR}/${checksum_file}" "${object_prefix}/${checksum_file}"

  rm -f "${tmp_file}" "${WORK_DIR}/${checksum_file}"
  date +%s > "${BACKUP_STATE_DIR}/last_full_success"
  echo "[full] Uploaded oss://${OSS_BACKUP_BUCKET}/${object_prefix}/${file_name}"
}

run_binlog_backup() {
  local binlog_dir="${WORK_DIR}/binlog"
  local uploaded_file="${BACKUP_STATE_DIR}/uploaded_binlogs.txt"
  local binlog_list binlog tmp_file uploaded_any=0
  local -a binlogs=()

  mkdir -p "${binlog_dir}"
  touch "${uploaded_file}"

  binlog_list="$(mysql_query -Nse "SHOW BINARY LOGS")"
  local last_size
  last_size="$(awk 'END { print $2 }' <<<"${binlog_list}")"
  # Flush active binlog when it has real events (>512 bytes) so 15-min RPO holds even on low write volume.
  if [[ "${last_size:-0}" =~ ^[0-9]+$ ]] && (( last_size > 512 )); then
    mysql_query -e "FLUSH BINARY LOGS"
    binlog_list="$(mysql_query -Nse "SHOW BINARY LOGS")"
  fi
  mapfile -t binlogs < <(awk '{print $1}' <<<"${binlog_list}")
  if (( ${#binlogs[@]} <= 1 )); then
    echo "[binlog] No completed binlog files to upload yet."
    date +%s > "${BACKUP_STATE_DIR}/last_binlog_success"
    return 0
  fi

  # Skip the last entry because MySQL is still writing the active binlog.
  for binlog in "${binlogs[@]:0:${#binlogs[@]}-1}"; do
    if grep -qxF "${binlog}" "${uploaded_file}"; then
      continue
    fi
    tmp_file="${binlog_dir}/${binlog}.gz"
    container_exec cat "/var/lib/mysql/${binlog}" | gzip -c > "${tmp_file}"
    oss_upload "${tmp_file}" "${OSS_BACKUP_PREFIX}/binlog/${binlog}.gz"
    printf '%s\n' "${binlog}" >> "${uploaded_file}"
    rm -f "${tmp_file}"
    uploaded_any=1
  done

  date +%s > "${BACKUP_STATE_DIR}/last_binlog_success"
  if (( uploaded_any == 0 )); then
    echo "[binlog] No new completed binlog files."
  else
    echo "[binlog] Uploaded completed binlog files to OSS."
  fi
}

case "${BACKUP_MODE}" in
  full) run_full_backup ;;
  binlog) run_binlog_backup ;;
esac
