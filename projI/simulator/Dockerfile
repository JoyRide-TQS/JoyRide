# ---- Build stage ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app

# Download dependencies first so they are cached between builds
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw -B dependency:go-offline

COPY src src
RUN ./mvnw -B package -DskipTests

# ---- Runtime stage ----
FROM eclipse-temurin:21-jre
WORKDIR /app

# The same fixes as the backend's image (projI/backend/Dockerfile): pebble is never run and carries Go stdlib CVEs, and
# glibc gets Ubuntu's fix for CVE-2026-136270 until the base image ships it. passwd and login.defs
# (CVE-2026-150246, no fix yet) are removed once the user exists.
RUN apt-get update \
    && apt-get install -y --no-install-recommends --only-upgrade libc6 libc-bin libc-gconv-modules-extra locales \
    && rm -rf /var/lib/apt/lists/* \
    && rm -f /usr/bin/pebble && useradd --system --create-home simulator \
    && apt-get purge -y passwd login.defs
USER simulator

COPY --from=build /app/target/*.jar app.jar

ENTRYPOINT ["java", "-jar", "app.jar"]
