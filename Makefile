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

.PHONY: check-env check-cxl-kit demo-up demo-down demo-reset demo-status demo-verify verify verify-backend verify-frontend verify-e2e \
	local-up local-down docker-build docker-push generate-db-init generate-db-schema build-knowledge

check-env:
	@test -x "$(JAVA_HOME)/bin/java" || (echo "Need JDK 21 at $(JAVA_HOME). Run: brew install openjdk@21" && exit 1)
	@test -x "$(MVN)" || (echo "Need Maven at $(MVN). Run: brew install maven" && exit 1)
	@command -v $(PNPM) >/dev/null || (echo "Need pnpm 11+" && exit 1)
	@test -f frontend-admin/package.json || (echo "Missing frontend-admin/package.json" && exit 1)

demo-up: check-env build-knowledge
	@mkdir -p "$(LOG_DIR)" backend/data
	@$(PNPM) --dir frontend-admin install --silent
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

demo-reset: demo-down
	@rm -f backend/erp-bootstrap/data/demo.mv.db backend/erp-bootstrap/data/demo.trace.db backend/data/demo.mv.db backend/data/demo.trace.db
	@echo "H2 database files removed. Run make demo-up to reseed."

demo-status:
	@curl -fsS http://localhost:8080/actuator/health || echo "backend down"
	@echo ""
	@curl -fsS http://localhost:5173 >/dev/null && echo "frontend up on 5173" || echo "frontend down"

verify-backend: check-env build-knowledge
	cd backend && JAVA_HOME="$(JAVA_HOME)" $(MVN) -q test

verify-frontend: check-env
	cd frontend-admin && $(PNPM) run typecheck && $(PNPM) run build

verify-e2e: check-env
	@rm -f backend/erp-bootstrap/data/demo.mv.db backend/erp-bootstrap/data/demo.trace.db backend/data/demo.mv.db backend/data/demo.trace.db
	cd e2e && $(PNPM) install --silent && $(PNPM) exec playwright test

demo-verify: check-env
	@$(MAKE) demo-down
	@rm -f backend/erp-bootstrap/data/demo.mv.db backend/erp-bootstrap/data/demo.trace.db backend/data/demo.mv.db backend/data/demo.trace.db
	cd e2e && $(PNPM) install --silent && $(PNPM) exec playwright test --config=playwright-demo.config.ts

verify: build-knowledge verify-backend verify-frontend
	@echo "Backend tests and frontend checks passed. E2E: make verify-e2e"

generate-db-init:
	bash scripts/generate-db-init.sh

generate-db-schema: check-env
	bash scripts/generate-db-schema.sh

build-knowledge:
	node scripts/build-knowledge-bundle.mjs

check-cxl-kit:
	@test -f "$(CXL_AI_COPILOT_KIT_DIR)/java/pom.xml" || (echo "Missing cxl-ai-copilot-kit at $(CXL_AI_COPILOT_KIT_DIR). Run with CXL_AI_COPILOT_KIT_DIR=/path/to/cxl-ai-copilot-kit (or export it)" && exit 1)

local-up: check-cxl-kit
	@command -v "$(DOCKER)" >/dev/null 2>&1 || (echo "Need Docker to start local stack" && exit 1)
	CXL_AI_COPILOT_KIT_DIR="$(CXL_AI_COPILOT_KIT_DIR)" $(DOCKER) compose -f deploy/local/docker-compose.yml up -d --build

local-down:
	@command -v "$(DOCKER)" >/dev/null 2>&1 || (echo "Need Docker to stop local stack" && exit 1)
	$(DOCKER) compose -f deploy/local/docker-compose.yml down

docker-build: check-cxl-kit build-knowledge
	@command -v "$(DOCKER)" >/dev/null 2>&1 || (echo "Need Docker with buildx to build images" && exit 1)
	@test -n "$(TAG)" || (echo "TAG is required (defaults to git short sha)" && exit 1)
	$(DOCKER) buildx build --platform "$(PLATFORM)" --build-context cxl_kit="$(CXL_AI_COPILOT_KIT_DIR)" -f deploy/docker/backend.Dockerfile -t "erp-backend:$(TAG)" --load .
	$(DOCKER) buildx build --platform "$(PLATFORM)" --build-context cxl_kit="$(CXL_AI_COPILOT_KIT_DIR)" -f deploy/docker/web.Dockerfile -t "erp-web:$(TAG)" --load .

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
