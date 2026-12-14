# syntax=docker/dockerfile:1
# ---------------------------------------------------------------------------------------------
# VaultBank web image: builds the React app, then serves it with nginx, which also reverse-proxies
# /api to the backend. The browser therefore talks to ONE origin: no CORS, and the refresh token
# could later move to an httpOnly SameSite=Strict cookie without any cross-site complications.
# ---------------------------------------------------------------------------------------------
FROM node:24-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY . .
RUN npm run build

# The "unprivileged" nginx runs as a non-root user and listens on 8080
FROM nginxinc/nginx-unprivileged:stable-alpine
# Files in templates/ go through envsubst at startup (BACKEND_URL); the result lands in conf.d/
COPY nginx/default.conf.template /etc/nginx/templates/default.conf.template
COPY nginx/security-headers.conf nginx/proxy-headers.conf /etc/nginx/snippets/
COPY --from=build /app/dist /usr/share/nginx/html

ENV BACKEND_URL=http://backend:8080
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=10s --retries=3 \
    CMD wget -qO- http://127.0.0.1:8080/healthz > /dev/null || exit 1
