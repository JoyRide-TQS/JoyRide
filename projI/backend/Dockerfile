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
# /app/logs: where Docker Compose has the backend write its JSON log file, on a volume that takes this owner
RUN rm -f /usr/bin/pebble && useradd --system --create-home spring && mkdir /app/logs && chown spring /app/logs
USER spring

COPY --from=build /app/target/*.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
