# syntax=docker/dockerfile:1
# 1) Frontend: Angular build (Node only exists in this stage).
FROM node:24-alpine AS web
WORKDIR /web
COPY frontend/package.json frontend/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY frontend/ ./
# Build version for the footer: <short commit>-DD-MM-YYYY. Only .git/HEAD and the refs enter the
# context (.dockerignore); BUILD_COMMIT overrides them. The wildcard lets the build run without .git.
ARG BUILD_COMMIT=""
ARG BUILD_TIMEZONE=America/Sao_Paulo
COPY .gi[t]/ /git/
RUN BUILD_COMMIT="$BUILD_COMMIT" BUILD_TIMEZONE="$BUILD_TIMEZONE" \
    npx ng build --define "BUILD_VERSION='$(node scripts/build-version.mjs /git)'"

# 2) Backend: Spring Boot jar with the built frontend in static/.
FROM eclipse-temurin:25-jdk-alpine AS build
WORKDIR /src
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN --mount=type=cache,target=/root/.m2 ./mvnw -q -B dependency:go-offline
COPY src/main src/main
COPY --from=web /web/dist/ src/main/resources/static/
RUN --mount=type=cache,target=/root/.m2 ./mvnw -q -B -DskipTests package \
 && java -Djarmode=tools -jar target/app.jar extract --layers --launcher --destination /extracted

FROM eclipse-temurin:25-jre-alpine
RUN mkdir -p /data/photos && chown -R 65532:65532 /data
WORKDIR /app
COPY --from=build /extracted/dependencies/ ./
COPY --from=build /extracted/spring-boot-loader/ ./
COPY --from=build /extracted/snapshot-dependencies/ ./
COPY --from=build /extracted/application/ ./
USER 65532:65532
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:+UseSerialGC -Xss512k -XX:TieredStopAtLevel=1 -Djava.io.tmpdir=/tmp"
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
  CMD wget -q -O /dev/null http://127.0.0.1:8080/actuator/health || exit 1
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
