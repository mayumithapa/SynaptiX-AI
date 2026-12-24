# syntax=docker/dockerfile:1.7
# Multi-stage build. Stage 1 bakes the jar with the Maven wrapper + a hot .m2 cache.
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /src
# Bring in build descriptor first so dependencies cache across source edits.
COPY backend/pom.xml backend/mvnw backend/mvnw.cmd ./
COPY backend/.mvn/ .mvn/
RUN ./mvnw -B -ntp -DskipTests dependency:go-offline || true
COPY backend/src/ src/
RUN ./mvnw -B -ntp -DskipTests package && \
    cp target/synaptix-ai-backend-*.jar /tmp/app.jar

# Stage 2: slim JRE runtime. Headless *disabled* — the container is expected to run the
# benchmark endpoint only; a real desktop is only available when the host runs the jar.
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S synaptix && adduser -S synaptix -G synaptix
COPY --from=build /tmp/app.jar /app/app.jar
RUN chown -R synaptix:synaptix /app
USER synaptix
ENV JAVA_TOOL_OPTIONS="-XX:+UseZGC -XX:MaxRAMPercentage=75"
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=3s --retries=5 \
  CMD wget -qO- http://localhost:8080/actuator/health | grep -q '"UP"' || exit 1
ENTRYPOINT ["java","-jar","/app/app.jar"]
