# syntax=docker/dockerfile:1

FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /build

COPY backend/ ./
RUN mvn -B -ntp -DskipTests -pl erp-bootstrap -am package

FROM eclipse-temurin:21-jre-alpine AS runtime

RUN addgroup -S erp && adduser -S erp -G erp
WORKDIR /app

COPY --from=builder /build/erp-bootstrap/target/erp-bootstrap-*.jar /app/app.jar
RUN chown -R erp:erp /app

USER erp
EXPOSE 8080

ENV SPRING_PROFILES_ACTIVE=prod
ENV JAVA_OPTS=""

HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD wget -qO- http://127.0.0.1:8080/actuator/health/readiness >/dev/null 2>&1 || exit 1

ENTRYPOINT ["sh", "-c", "exec java ${JAVA_OPTS:-} -jar /app/app.jar"]
