#!/usr/bin/env bash
set -euo pipefail

DEPLOY_DIR="${DEPLOY_DIR:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/deploy}"
COMPOSE_FILE="${COMPOSE_FILE:-${DEPLOY_DIR}/docker-compose.yml}"
ENV_FILE="${ENV_FILE:-${DEPLOY_DIR}/.env}"
SRC_DIR="${SRC_DIR:-${DEPLOY_DIR}/../src}"
PUBLIC_URL="${PUBLIC_URL:-http://127.0.0.1:1080/}"
ROLLBACK_FILE="${DEPLOY_DIR}/.last_release_tag"

[[ -f "${ENV_FILE}" ]] || { echo "Missing ${ENV_FILE}" >&2; exit 1; }
[[ -d "${SRC_DIR}" ]] || { echo "Missing ${SRC_DIR}" >&2; exit 1; }

compose() {
  IMAGE_TAG="${TAG}" docker compose -f "${COMPOSE_FILE}" --env-file "${ENV_FILE}" "$@"
}

set_env_tag() {
  local tag="$1" tmp
  tmp="$(mktemp "${ENV_FILE}.XXXXXX")"
  grep -v '^IMAGE_TAG=' "${ENV_FILE}" > "${tmp}" || true
  printf 'IMAGE_TAG=%s\n' "${tag}" >> "${tmp}"
  chmod --reference="${ENV_FILE}" "${tmp}" 2>/dev/null || true
  mv "${tmp}" "${ENV_FILE}"
}

ensure_dockerfile_patch() {
  local dockerfile="${SRC_DIR}/deploy/docker/backend.Dockerfile" settings="${SRC_DIR}/.mvn/settings.xml"
  [[ -f "${settings}" ]] || return 0
  grep -q '/tmp/maven-settings.xml' "${dockerfile}" && return 0
  echo "Applying Maven mirror patch to backend.Dockerfile" >&2
  python3 - "${dockerfile}" <<'PY'
import sys
path = sys.argv[1]
text = open(path, encoding='utf-8').read()
text = text.replace(
    "COPY --from=kb-builder /build/repo/backend/erp-assistant/src/main/resources/knowledge-bundle /build/repo/backend/erp-assistant/src/main/resources/knowledge-bundle\nRUN cd /build/repo/backend \\\n    && mvn -B -ntp -DskipTests",
    "COPY --from=kb-builder /build/repo/backend/erp-assistant/src/main/resources/knowledge-bundle /build/repo/backend/erp-assistant/src/main/resources/knowledge-bundle\nCOPY .mvn/settings.xml /tmp/maven-settings.xml\nRUN cd /build/repo/backend \\\n    && mvn -B -ntp -s /tmp/maven-settings.xml -DskipTests",
    1,
)
open(path, 'w', encoding='utf-8').write(text)
PY
}

verify() {
  local deadline=$((SECONDS + 90))
  until compose exec -T erp-backend wget -qO- http://127.0.0.1:8080/actuator/health/readiness 2>/dev/null | grep -q '"status":"UP"'; do
    (( SECONDS < deadline )) || { echo "Backend readiness check failed" >&2; return 1; }
    sleep 1
  done
  until curl -fsS --max-time 5 "${PUBLIC_URL}" >/dev/null; do
    (( SECONDS < deadline )) || { echo "Public URL check failed: ${PUBLIC_URL}" >&2; return 1; }
    sleep 1
  done
  echo "Release ${TAG} is serving ${PUBLIC_URL}"
}

rollback() {
  local prev="$1"
  [[ -n "${prev}" ]] || { echo "No previous release tag to roll back to" >&2; exit 1; }
  echo "Rolling back to ${prev}" >&2
  TAG="${prev}"
  set_env_tag "${TAG}"
  compose up -d --no-build erp-backend erp-web
  verify
}

mode="release"
if [[ "${1:-}" == "--rollback" ]]; then
  mode="rollback"
  shift
fi

if [[ "${mode}" == "rollback" ]]; then
  prev="${1:-}"
  if [[ -z "${prev}" && -f "${ROLLBACK_FILE}" ]]; then
    prev="$(cat "${ROLLBACK_FILE}")"
  fi
  rollback "${prev}"
  exit 0
fi

TAG="${1:-}"
if [[ -z "${TAG}" ]]; then
  echo "Usage: $0 <image-tag>" >&2
  exit 1
fi
[[ "${TAG}" != "latest" ]] || { echo "TAG=latest is not allowed" >&2; exit 1; }

current_image="$(docker inspect --format '{{.Config.Image}}' erp-prod-erp-backend-1 2>/dev/null || true)"
previous_tag="${current_image##*:}"
[[ -n "${previous_tag}" && "${previous_tag}" != "${current_image}" ]] || previous_tag=""

ensure_dockerfile_patch

echo "Building images for tag ${TAG} (old tag: ${previous_tag:-none})..." >&2
compose build

start_ts="$(date +%s)"
set_env_tag "${TAG}"
compose up -d --no-build erp-backend erp-web
if ! verify; then
  echo "Verification failed for ${TAG}; rolling back to ${previous_tag:-none}" >&2
  rollback "${previous_tag:-}"
  exit 1
fi
end_ts="$(date +%s)"

if [[ -n "${previous_tag}" && "${previous_tag}" != "${TAG}" ]]; then
  printf '%s\n' "${previous_tag}" > "${ROLLBACK_FILE}"
fi

for image in erp-backend erp-web; do
  docker image ls --format '{{.Tag}}' "${image}" \
    | grep -v '^<none>$' \
    | grep -v -x 'prod' \
    | tail -n +4 \
    | while read -r old; do docker rmi "${image}:${old}" >/dev/null 2>&1 || true; done
done

echo "Switch finished in $((end_ts - start_ts))s; rollback tag: ${previous_tag:-none}"
