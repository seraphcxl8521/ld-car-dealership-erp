# syntax=docker/dockerfile:1

FROM --platform=$BUILDPLATFORM node:22-alpine AS kb-builder
WORKDIR /build/repo
COPY --from=cxl_kit /packages/knowledge-bundle-cli/src /build/cxl-ai-copilot-kit/packages/knowledge-bundle-cli/src
ENV CXL_AI_COPILOT_KIT_DIR=/build/cxl-ai-copilot-kit
COPY scripts/build-knowledge-bundle.mjs /build/repo/scripts/build-knowledge-bundle.mjs
COPY scripts/knowledge-bundle.config.mjs /build/repo/scripts/knowledge-bundle.config.mjs
COPY docs/help /build/repo/docs/help
COPY docs/product-specs /build/repo/docs/product-specs
COPY GLOSSARY.md /build/repo/GLOSSARY.md
COPY frontend-admin/src /build/repo/frontend-admin/src
COPY backend/ /build/repo/backend/
RUN node /build/repo/scripts/build-knowledge-bundle.mjs

FROM --platform=$BUILDPLATFORM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /build/repo
COPY --from=cxl_kit /java/ /build/cxl-ai-copilot-kit/java/
RUN --mount=type=secret,id=maven_settings,target=/tmp/maven-settings.xml \
    --mount=type=cache,id=maven-repo,target=/root/.m2/repository \
    cd /build/cxl-ai-copilot-kit/java \
    && mvn -B -ntp -s /tmp/maven-settings.xml -Dmaven.test.skip=true clean install
COPY backend/ /build/repo/backend/
COPY --from=kb-builder /build/repo/backend/erp-assistant/src/main/resources/knowledge-bundle /build/repo/backend/erp-assistant/src/main/resources/knowledge-bundle
RUN --mount=type=secret,id=maven_settings,target=/tmp/maven-settings.xml \
    --mount=type=cache,id=maven-repo,target=/root/.m2/repository \
    cd /build/repo/backend \
    && mvn -B -ntp -s /tmp/maven-settings.xml -Dmaven.test.skip=true -pl erp-bootstrap -am package

FROM eclipse-temurin:21-jre-alpine AS runtime

RUN addgroup -S erp && adduser -S erp -G erp
WORKDIR /app

COPY --from=builder /build/repo/backend/erp-bootstrap/target/erp-bootstrap-*.jar /app/app.jar
RUN chown -R erp:erp /app

USER erp
EXPOSE 8080

ENV SPRING_PROFILES_ACTIVE=prod
ENV JAVA_OPTS=""

HEALTHCHECK --interval=3s --timeout=2s --start-interval=2s --start-period=30s --retries=10 \
    CMD wget -qO- http://127.0.0.1:8080/actuator/health/readiness >/dev/null 2>&1 || exit 1

STOPSIGNAL SIGTERM

ENTRYPOINT ["sh", "-c", "exec java ${JAVA_OPTS:-} -jar /app/app.jar"]
