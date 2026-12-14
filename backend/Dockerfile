# syntax=docker/dockerfile:1
# ---------------------------------------------------------------------------------------------
# VaultBank API image.
#   Stage 1 builds the jar with the Maven wrapper (dependencies cached between builds).
#   Stage 2 runs it on a JRE only, as a non-root user, from Spring Boot's layered extraction:
#   dependencies change rarely and the app code often, so a code change re-pushes only a small layer.
# Tests are NOT run here: CI runs `mvnw verify` (Testcontainers needs a Docker daemon, which a
# Docker build does not have). This file only packages code that CI has already verified.
# ---------------------------------------------------------------------------------------------
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace

# Dependencies first: this layer is reused until pom.xml changes
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
# A Windows checkout may have CRLF line endings, which break the script in Linux
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -ntp -q dependency:go-offline

COPY src/ src/
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -ntp -q package -DskipTests \
 && java -Djarmode=tools -jar target/vaultbank-*.jar extract --layers --launcher --destination target/extracted

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S vaultbank && adduser -S -G vaultbank -H -s /sbin/nologin vaultbank
WORKDIR /app

# Least-frequently-changing layers first
COPY --from=build /workspace/target/extracted/dependencies/ ./
COPY --from=build /workspace/target/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/target/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/target/extracted/application/ ./

USER vaultbank
EXPOSE 8080

# Size the heap from the container's memory limit (not the host's) and die cleanly on OOM, so the
# orchestrator restarts a healthy process instead of keeping a broken one alive.
ENV TZ=UTC \
    SERVER_PORT=8080 \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"

# Readiness = DB reachable and app fully started (Spring Boot probe groups)
HEALTHCHECK --interval=10s --timeout=3s --start-period=90s --retries=5 \
    CMD wget -qO- http://localhost:8080/actuator/health/readiness > /dev/null || exit 1

ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
