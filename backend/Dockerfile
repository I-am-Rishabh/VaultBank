# syntax=docker/dockerfile:1
# ---------------------------------------------------------------------------------------------
# VaultBank API image.
#   Stage 1 builds the jar with the Maven wrapper (dependencies cached between builds).
#   Stage 2 runs it on a JRE only, as a non-root user, from Spring Boot's layered extraction:
#   dependencies change rarely and the app code often, so a code change re-pushes only a small layer.
#   It also creates a CDS archive for faster startup (see below).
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
 && java -Djarmode=tools -jar target/vaultbank-*.jar extract --layers --destination target/extracted \
 && mv target/extracted/application/vaultbank-*.jar target/extracted/application/application.jar

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S vaultbank && adduser -S -G vaultbank -H -s /sbin/nologin vaultbank
WORKDIR /app

# Least-frequently-changing layers first
COPY --from=build /workspace/target/extracted/dependencies/ ./
COPY --from=build /workspace/target/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/target/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/target/extracted/application/ ./

# Class Data Sharing: a training run loads the classes the app needs at startup and archives them, so
# every later start maps the archive instead of parsing thousands of classes again. That cuts startup a
# lot on small CPUs (Render's free tier gives the container 0.1 CPU). spring.context.exit=onRefresh stops
# early in startup; the flags below keep that run away from a database (JPA initialises early and would
# otherwise run Flyway), and give it a placeholder JWT key ("cds-training-run-only-never-used-to-sign-anything"
# in base64). They apply to this training run only, never to the real application.
RUN java -XX:ArchiveClassesAtExit=application.jsa -Dspring.context.exit=onRefresh \
        -Dspring.flyway.enabled=false \
        -Dspring.jpa.hibernate.ddl-auto=none \
        -Dspring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect \
        -Dspring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false \
        -Dapp.security.jwt.secret=Y2RzLXRyYWluaW5nLXJ1bi1vbmx5LW5ldmVyLXVzZWQtdG8tc2lnbi1hbnl0aGluZw== \
        -jar application.jar > /dev/null \
 && chown vaultbank:vaultbank application.jsa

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

ENTRYPOINT ["java", "-XX:SharedArchiveFile=application.jsa", "-jar", "application.jar"]
