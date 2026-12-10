# Multi-stage Dockerfile for any Enterprise IAM Spring Boot service (DEF-060).
# Build from repository root:
#   docker build -f deploy/docker/backend.Dockerfile --build-arg SERVICE_MODULE=iam-gateway -t enterprise-iam/iam-gateway:latest .
FROM maven:3.9.9-eclipse-temurin-21 AS builder
WORKDIR /workspace
ARG SERVICE_MODULE

COPY backend/pom.xml backend/pom.xml
COPY backend/iam-dependencies backend/iam-dependencies
COPY backend/iam-framework backend/iam-framework
COPY backend/iam-test-support backend/iam-test-support
COPY backend/${SERVICE_MODULE} backend/${SERVICE_MODULE}
COPY backend backend

RUN mvn -f backend/pom.xml -pl ${SERVICE_MODULE} -am -DskipTests package

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
ARG SERVICE_MODULE

RUN addgroup -S iam && adduser -S iam -G iam
COPY --from=builder /workspace/backend/${SERVICE_MODULE}/target/${SERVICE_MODULE}-*.jar /app/app.jar
RUN chown -R iam:iam /app
USER iam

ENV JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
