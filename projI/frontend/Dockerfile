# Production image: builds the app with Node, then serves the static files with nginx.

# --- Build stage ---
FROM node:26-alpine AS build
WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci --ignore-scripts

COPY index.html vite.config.ts tsconfig.json tsconfig.app.json tsconfig.node.json ./
COPY public ./public
COPY src ./src
RUN npm run build

# --- Runtime stage ---
FROM nginxinc/nginx-unprivileged:1.30-alpine
# The API and Keycloak the app talks to, allowed by the Content Security Policy (nginx.conf.template). They must match
# VITE_API_URL and VITE_KEYCLOAK_URL of the build; override them with environment variables when they differ.
ENV JOYRIDE_API_URL=http://localhost:8080 \
    JOYRIDE_KEYCLOAK_URL=http://localhost:8180
# Templates in /etc/nginx/templates are filled in with the environment variables when the container starts
COPY nginx.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 8080
