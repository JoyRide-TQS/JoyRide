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
FROM quay.io/keycloak/keycloak:26.4.0
COPY --from=build /app/dist_keycloak/joyride-keycloak-theme.jar /opt/keycloak/providers/
