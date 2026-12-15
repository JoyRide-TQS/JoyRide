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

# pebble (Ubuntu's service manager, shipped in the base image) is never run by this image and carries
# Go stdlib CVEs (e.g. CVE-2026-97054, HIGH): remove it instead of ignoring them in Trivy.
# glibc of the base image has CVE-2026-136270 (HIGH), fixed by Ubuntu in 2.43-2ubuntu2.8: upgrade only its packages
# until eclipse-temurin:21-jre ships the fix (then this changes nothing and can go).
# /app/logs: where Docker Compose has the backend write its JSON log file, on a volume that takes this owner
# /simulator/generated: where it writes the fleet simulator's scenario (SCRUM-429), on a volume that takes this owner
RUN apt-get update \
    && apt-get install -y --no-install-recommends --only-upgrade libc6 libc-bin libc-gconv-modules-extra locales \
    && rm -rf /var/lib/apt/lists/* \
    && rm -f /usr/bin/pebble && useradd --system --create-home spring && mkdir /app/logs /simulator /simulator/generated \
    && chown spring /app/logs /simulator/generated
USER spring

COPY --from=build /app/target/*.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
