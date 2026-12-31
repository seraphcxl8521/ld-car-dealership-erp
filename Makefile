SHELL := /bin/bash
ROOT := $(CURDIR)
JAVA_HOME ?= /opt/homebrew/opt/openjdk@21
MVN ?= /opt/homebrew/bin/mvn
PNPM ?= pnpm
TAG ?= $(shell git rev-parse --short HEAD)
PLATFORM ?= linux/amd64
DOCKER ?= docker
CXL_AI_COPILOT_KIT_DIR ?= $(abspath $(ROOT)/../cxl-ai-copilot-kit)
ACR_REGISTRY ?=
ACR_NAMESPACE ?=
LOG_DIR := $(ROOT)/.run
BACKEND_LOG := $(LOG_DIR)/backend.log
FRONTEND_LOG := $(LOG_DIR)/frontend.log
DEMO_COMPOSE_FILE := docker-compose.demo.yml
LOCAL_COMPOSE_FILE := deploy/local/docker-compose.yml
# Docker builds reuse the host Maven/npm mirror config when present, else repo defaults.
MAVEN_SETTINGS_FILE ?= $(shell test -f $$HOME/.m2/settings.xml && echo $$HOME/.m2/settings.xml || echo $(ROOT)/deploy/docker/maven-settings.xml)
NPMRC_FILE ?= $(shell test -f $$HOME/.npmrc && echo $$HOME/.npmrc || echo $(ROOT)/deploy/docker/npmrc)
export MAVEN_SETTINGS_FILE NPMRC_FILE
DEMO_MYSQL_PORT ?= 3306
DEMO_REDIS_PORT ?= 6379
DEMO_MYSQL_ROOT_PASSWORD ?= erp_demo_root_password
DEMO_REDIS_PASSWORD ?=
TEST_CLASS ?=
export DEMO_MYSQL_PORT DEMO_REDIS_PORT DEMO_MYSQL_ROOT_PASSWORD DEMO_REDIS_PASSWORD
export DEMO_DB_HOST = 127.0.0.1
export DEMO_DB_PORT = $(DEMO_MYSQL_PORT)
export DEMO_DB_NAME = erp_demo
export DEMO_DB_PASSWORD = $(DEMO_MYSQL_ROOT_PASSWORD)
export DEMO_REDIS_HOST = 127.0.0.1
export DEMO_REDIS_PASSWORD
export TEST_DB_PORT = $(DEMO_MYSQL_PORT)
export TEST_DB_PASSWORD = $(DEMO_MYSQL_ROOT_PASSWORD)
export TEST_REDIS_PORT = $(DEMO_REDIS_PORT)
export TEST_REDIS_PASSWORD = $(DEMO_REDIS_PASSWORD)
# Map generic compose variable names onto the demo defaults.
DEMO_COMPOSE_ENV := MYSQL_PORT="$(DEMO_MYSQL_PORT)" MYSQL_ROOT_PASSWORD="$(DEMO_MYSQL_ROOT_PASSWORD)" REDIS_PORT="$(DEMO_REDIS_PORT)" REDIS_PASSWORD="$(DEMO_REDIS_PASSWORD)"
DEMO_COMPOSE := $(DEMO_COMPOSE_ENV) $(DOCKER) compose -f $(DEMO_COMPOSE_FILE)
LOCAL_COMPOSE := $(DOCKER) compose -f $(LOCAL_COMPOSE_FILE)

.PHONY: check-env check-cxl-kit demo-up demo-down demo-reset demo-infra-reset demo-status demo-verify verify verify-backend verify-integration verify-frontend verify-e2e \
	local-up local-down docker-build docker-push generate-db-init generate-db-schema build-knowledge

check-env:
	@test -x "$(JAVA_HOME)/bin/java" || (echo "Need JDK 21 at $(JAVA_HOME). Run: brew install openjdk@21" && exit 1)
	@test -x "$(MVN)" || (echo "Need Maven at $(MVN). Run: brew install maven" && exit 1)
	@command -v $(PNPM) >/dev/null || (echo "Need pnpm 11+" && exit 1)
	@test -f frontend-admin/package.json || (echo "Missing frontend-admin/package.json" && exit 1)

demo-up: check-env build-knowledge
	@command -v "$(DOCKER)" >/dev/null 2>&1 || (echo "Need Docker to start MySQL/Redis" && exit 1)
	@mkdir -p "$(LOG_DIR)"
	@CI=true $(PNPM) --dir frontend-admin install --silent
	@$(DEMO_COMPOSE) up -d --wait
	@$(DEMO_COMPOSE) exec -T mysql sh -c 'mysql -uroot -p"$$MYSQL_ROOT_PASSWORD" --default-character-set=utf8mb4 -e "CREATE DATABASE IF NOT EXISTS erp_demo CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"'
	@if curl -fsS http://localhost:8080/actuator/health >/dev/null 2>&1; then \
		echo "Backend already running on 8080"; \
	else \
		echo "Starting backend on 8080 (log: $(BACKEND_LOG))"; \
		( cd backend && JAVA_HOME="$(JAVA_HOME)" $(MVN) -q -DskipTests -pl erp-bootstrap -am install ) && \
		cd backend/erp-bootstrap && \
			JAVA_HOME="$(JAVA_HOME)" nohup $(MVN) -q spring-boot:run -Dspring-boot.run.profiles=demo \
			> "$(LOG_DIR)/backend.log" 2>&1 & echo $$! > "$(LOG_DIR)/backend.pid"; \
		for i in $$(seq 1 60); do \
			curl -fsS http://localhost:8080/actuator/health >/dev/null 2>&1 && break; \
			sleep 1; \
		done; \
		curl -fsS http://localhost:8080/actuator/health >/dev/null 2>&1 || (echo "Backend failed to start; see $(BACKEND_LOG)" && exit 1); \
	fi
	@if curl -fsS http://localhost:5173 >/dev/null 2>&1; then \
		echo "Frontend already running on 5173"; \
	else \
		echo "Starting frontend on 5173 (log: $(FRONTEND_LOG))"; \
		cd frontend-admin && VITE_DEMO_MODE=true nohup $(PNPM) dev > "$(LOG_DIR)/frontend.log" 2>&1 & \
			echo $$! > "$(LOG_DIR)/frontend.pid"; \
		sleep 2; \
		curl -fsS http://localhost:5173 >/dev/null 2>&1 || (echo "Frontend failed to start; see $(FRONTEND_LOG)" && exit 1); \
	fi
	@echo ""
	@echo "Demo ready: http://localhost:5173"
	@echo "Login: tenant 1001 / sales-a1 / demo1234"

demo-down:
	@for name in frontend backend; do \
		if test -f "$(LOG_DIR)/$$name.pid"; then \
			pid=$$(cat "$(LOG_DIR)/$$name.pid"); \
			kill "$$pid" 2>/dev/null || true; \
			rm -f "$(LOG_DIR)/$$name.pid"; \
		fi; \
	done
	@pkill -f 'spring-boot:run.*erp-bootstrap' 2>/dev/null || true
	@pkill -f 'vite.*frontend-admin' 2>/dev/null || true
	@echo "Demo processes stopped."

demo-infra-reset:
	@command -v "$(DOCKER)" >/dev/null 2>&1 || (echo "Need Docker to reset erp_demo/Redis" && exit 1)
	@$(DEMO_COMPOSE) up -d --wait
	@$(DEMO_COMPOSE) exec -T mysql sh -c 'mysql -uroot -p"$$MYSQL_ROOT_PASSWORD" --default-character-set=utf8mb4 -e "DROP DATABASE IF EXISTS erp_demo; CREATE DATABASE erp_demo CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"'
	@$(DEMO_COMPOSE) exec -T redis sh -c 'if [ -n "$$REDIS_PASSWORD" ]; then redis-cli --no-auth-warning -a "$$REDIS_PASSWORD" -n 0 FLUSHDB; else redis-cli -n 0 FLUSHDB; fi'

demo-reset: demo-down
	@$(MAKE) --no-print-directory demo-infra-reset
	@echo "erp_demo database reset and Redis DB 0 cleared. Run make demo-up to reseed."

demo-status:
	@curl -fsS http://localhost:8080/actuator/health || echo "backend down"
	@echo ""
	@curl -fsS http://localhost:5173 >/dev/null && echo "frontend up on 5173" || echo "frontend down"

verify-backend: check-env build-knowledge
	cd backend && JAVA_HOME="$(JAVA_HOME)" $(MVN) -q test

verify-integration: check-env build-knowledge
	@command -v "$(DOCKER)" >/dev/null 2>&1 || (echo "Need Docker to run MySQL/Redis integration tests" && exit 1)
	@$(DEMO_COMPOSE) up -d --wait
	@$(DEMO_COMPOSE) exec -T mysql sh -c 'mysql -uroot -p"$$MYSQL_ROOT_PASSWORD" --default-character-set=utf8mb4 -e "DROP DATABASE IF EXISTS erp_test; CREATE DATABASE erp_test CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"'
	@$(DEMO_COMPOSE) exec -T redis sh -c 'if [ -n "$$REDIS_PASSWORD" ]; then redis-cli --no-auth-warning -a "$$REDIS_PASSWORD" -n 1 FLUSHDB; else redis-cli -n 1 FLUSHDB; fi'
	@set -euo pipefail; \
		cd backend; \
		if [ -n "$(TEST_CLASS)" ]; then \
			JAVA_HOME="$(JAVA_HOME)" $(MVN) -q -pl erp-bootstrap -am test -Dgroups=integration -Derp.test.excludedGroups=none -Dtest="$(TEST_CLASS)" -Dsurefire.failIfNoSpecifiedTests=false; \
		else \
			JAVA_HOME="$(JAVA_HOME)" $(MVN) -q -pl erp-bootstrap -am test -Dgroups=integration -Derp.test.excludedGroups=none; \
		fi

verify-frontend: check-env
	cd frontend-admin && $(PNPM) run typecheck && $(PNPM) run build

verify-e2e: check-env
	@$(MAKE) --no-print-directory demo-infra-reset
	cd e2e && CI=true $(PNPM) install --silent && $(PNPM) exec playwright test

demo-verify: check-env
	@$(MAKE) --no-print-directory demo-down
	@$(MAKE) --no-print-directory demo-infra-reset
	cd e2e && CI=true $(PNPM) install --silent && $(PNPM) exec playwright test --config=playwright-demo.config.ts

verify: build-knowledge verify-backend verify-frontend
	@echo "Backend tests and frontend checks passed. E2E: make verify-e2e"

generate-db-init:
	bash scripts/generate-db-init.sh

generate-db-schema:
	node scripts/generate-db-schema.mjs

build-knowledge:
	node scripts/build-knowledge-bundle.mjs

check-cxl-kit:
	@test -f "$(CXL_AI_COPILOT_KIT_DIR)/java/pom.xml" || (echo "Missing cxl-ai-copilot-kit at $(CXL_AI_COPILOT_KIT_DIR). Run with CXL_AI_COPILOT_KIT_DIR=/path/to/cxl-ai-copilot-kit (or export it)" && exit 1)

local-up: check-cxl-kit
	@command -v "$(DOCKER)" >/dev/null 2>&1 || (echo "Need Docker to start local stack" && exit 1)
	CXL_AI_COPILOT_KIT_DIR="$(CXL_AI_COPILOT_KIT_DIR)" $(LOCAL_COMPOSE) up -d --build

local-down:
	@command -v "$(DOCKER)" >/dev/null 2>&1 || (echo "Need Docker to stop local stack" && exit 1)
	$(LOCAL_COMPOSE) down

docker-build: check-cxl-kit build-knowledge
	@command -v "$(DOCKER)" >/dev/null 2>&1 || (echo "Need Docker with buildx to build images" && exit 1)
	@test -n "$(TAG)" || (echo "TAG is required (defaults to git short sha)" && exit 1)
	$(DOCKER) buildx build --platform "$(PLATFORM)" --build-context cxl_kit="$(CXL_AI_COPILOT_KIT_DIR)" --secret id=maven_settings,src="$(MAVEN_SETTINGS_FILE)" -f deploy/docker/backend.Dockerfile -t "erp-backend:$(TAG)" --load .
	$(DOCKER) buildx build --platform "$(PLATFORM)" --build-context cxl_kit="$(CXL_AI_COPILOT_KIT_DIR)" --secret id=npmrc,src="$(NPMRC_FILE)" -f deploy/docker/web.Dockerfile -t "erp-web:$(TAG)" --load .

docker-push:
	@command -v "$(DOCKER)" >/dev/null 2>&1 || (echo "Need Docker to push images" && exit 1)
	@test -n "$(ACR_REGISTRY)" || (echo "ACR_REGISTRY is required" && exit 1)
	@test -n "$(ACR_NAMESPACE)" || (echo "ACR_NAMESPACE is required" && exit 1)
	@test -n "$(TAG)" || (echo "TAG is required" && exit 1)
	@test "$(TAG)" != "latest" || (echo "TAG=latest is not allowed; push a git commit tag" && exit 1)
	$(DOCKER) tag "erp-backend:$(TAG)" "$(ACR_REGISTRY)/$(ACR_NAMESPACE)/erp-backend:$(TAG)"
	$(DOCKER) tag "erp-web:$(TAG)" "$(ACR_REGISTRY)/$(ACR_NAMESPACE)/erp-web:$(TAG)"
	$(DOCKER) push "$(ACR_REGISTRY)/$(ACR_NAMESPACE)/erp-backend:$(TAG)"
	$(DOCKER) push "$(ACR_REGISTRY)/$(ACR_NAMESPACE)/erp-web:$(TAG)"
