SHELL := /bin/bash
ROOT := $(CURDIR)
JAVA_HOME ?= /opt/homebrew/opt/openjdk@21
MVN ?= /opt/homebrew/bin/mvn
PNPM ?= pnpm
LOG_DIR := $(ROOT)/.run
BACKEND_LOG := $(LOG_DIR)/backend.log
FRONTEND_LOG := $(LOG_DIR)/frontend.log

.PHONY: check-env demo-up demo-down demo-reset demo-status verify verify-backend verify-frontend verify-e2e

check-env:
	@test -x "$(JAVA_HOME)/bin/java" || (echo "Need JDK 21 at $(JAVA_HOME). Run: brew install openjdk@21" && exit 1)
	@test -x "$(MVN)" || (echo "Need Maven at $(MVN). Run: brew install maven" && exit 1)
	@command -v $(PNPM) >/dev/null || (echo "Need pnpm 11+" && exit 1)
	@test -f frontend-admin/package.json || (echo "Missing frontend-admin/package.json" && exit 1)

demo-up: check-env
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
		cd frontend-admin && nohup $(PNPM) dev > "$(LOG_DIR)/frontend.log" 2>&1 & \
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

verify-backend: check-env
	cd backend && JAVA_HOME="$(JAVA_HOME)" $(MVN) -q test

verify-frontend: check-env
	cd frontend-admin && $(PNPM) run typecheck && $(PNPM) run build

verify-e2e: check-env
	cd e2e && $(PNPM) install --silent && $(PNPM) exec playwright test

verify: verify-backend verify-frontend
	@echo "Backend tests and frontend checks passed. E2E: make verify-e2e"
