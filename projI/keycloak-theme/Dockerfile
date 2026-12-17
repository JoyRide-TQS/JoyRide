# Keycloak with the JoyRide login theme (Keycloakify). Used by docker-compose.yaml for the keycloak service.

# --- Build stage: Keycloakify needs Node and Maven to package the theme as a jar ---
FROM node:26-alpine AS build
RUN apk add --no-cache maven
WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci --ignore-scripts

COPY index.html vite.config.ts tsconfig.json ./
COPY src ./src
RUN npm run build-keycloak-theme

# --- Runtime stage: the same Keycloak image, with the theme as a provider ---
FROM quay.io/keycloak/keycloak:26.8.3
# CVE-2026-91403 (HIGH): Java still trusts the certificate authority eMudhra, and Red Hat will not fix its package.
# Keycloak does not need it, so it is taken out of Java's truststore (and only then ignored in .trivyignore, SCRUM-447).
USER root
RUN keytool -delete -noprompt -alias emsignrootca-g1 -storepass changeit -keystore /etc/pki/java/cacerts \
    && ! keytool -list -storepass changeit -keystore /etc/pki/java/cacerts | grep -i emsign
USER 1000
COPY --from=build /app/dist_keycloak/joyride-keycloak-theme.jar /opt/keycloak/providers/
