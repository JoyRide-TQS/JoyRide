# Production image: builds the app with Node, then serves the static files with nginx.

# --- Build stage ---
FROM node:26-alpine AS build
WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci --ignore-scripts

COPY index.html vite.config.ts tsconfig.json tsconfig.app.json tsconfig.node.json ./
COPY public ./public
COPY src ./src
# The API is on the same origin, behind the reverse proxy (/api): "/" makes the app call /api/v1/... on the address it
# was loaded from. Pass another URL with --build-arg VITE_API_URL=... to call an API elsewhere.
ARG VITE_API_URL=/
# Stripe's publishable key (pk_test_...) for the card form; public by design. The build refuses any other kind of key.
ARG STRIPE_PUBLIC_KEY=
RUN VITE_API_URL="$VITE_API_URL" STRIPE_PUBLIC_KEY="$STRIPE_PUBLIC_KEY" npm run build

# --- Runtime stage ---
# The official image, which is rebuilt with each nginx release and its security fixes (nginx-unprivileged falls months
# behind, SCRUM-447), made to run without root: the server listens on 8080 and writes only where the nginx user may.
FROM nginx:1.30-alpine
RUN apk upgrade --no-cache \
    && sed -i -e '/^user /d' -e 's,^pid .*,pid /tmp/nginx.pid;,' /etc/nginx/nginx.conf \
    && rm /etc/nginx/conf.d/default.conf && chown nginx /etc/nginx/conf.d /var/cache/nginx
USER nginx
# The API and Keycloak the app talks to, allowed by the Content Security Policy (nginx.conf.template). They must match
# VITE_API_URL and VITE_KEYCLOAK_URL of the build; override them with environment variables when they differ. Both are
# on the app's own origin by default (/api and /auth, behind the reverse proxy: 'self' in the policy), so both are
# empty. JOYRIDE_GEOCODING_URL is the geocoder the hub form asks for a place's address (VITE_GEOCODING_URL).
ENV JOYRIDE_API_URL= \
    JOYRIDE_KEYCLOAK_URL= \
    JOYRIDE_GEOCODING_URL=https://nominatim.openstreetmap.org
# Templates in /etc/nginx/templates are filled in with the environment variables when the container starts
COPY nginx.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 8080
