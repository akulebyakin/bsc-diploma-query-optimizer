# syntax=docker/dockerfile:1
# Production image of the SPA (ADR 0025, docs/backend/deployment.md): real API on the same origin, no mock.
#
#   docker build --build-arg REVISION=$(git rev-parse HEAD) -t qopt-web qopt-web
#
# The build context is this directory (see .dockerignore). Builds behind a TLS-intercepting proxy: pass its CA as a
# build secret, e.g. --secret id=extra_ca,src=ca.crt (never stored in a layer).

ARG NODE_IMAGE=node:22.23.5-alpine
# The official image, run unprivileged below in the same way as nginxinc/nginx-unprivileged. The unprivileged image was
# the first choice, but its newest tag (1.30.6, built 2026-10-19) had 9 HIGH/CRITICAL findings fixed in nginx 1.30.8,
# musl 1.2.6-r3 and zlib 1.3.2-r1 (trivy, 2026-11-25; docs/backend/deployment.md). Switch back once it catches up.
ARG NGINX_IMAGE=nginx:1.30.8-alpine-slim

FROM ${NODE_IMAGE} AS build
WORKDIR /web
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm \
    --mount=type=secret,id=extra_ca,required=false \
    if [ -s /run/secrets/extra_ca ]; then export NODE_EXTRA_CA_CERTS=/run/secrets/extra_ca; fi; \
    npm ci --no-audit --no-fund
COPY . .
# The values of .env.production, set here as well so that a local .env file cannot switch the mock on.
ENV VITE_API_MOCK=false \
    VITE_API_BASE_URL=/api/v1
# Source maps are not published (vite.config.ts makes hidden ones); the build must not contain the mock API (the
# build leaves out the mock service worker; the check fails otherwise). The hashes of the inline scripts of index.html
# go into the content security policy.
RUN npm run build \
 && find dist -name '*.map' -delete \
 && node scripts/check-production-build.mjs dist \
 && hashes="$(node scripts/csp-hashes.mjs dist/index.html)" \
 && sed "s|'sha256-FILLED-IN-BY-THE-IMAGE-BUILD'|${hashes}|" nginx/security-headers.conf > /web/security-headers.conf \
 && ! grep -q FILLED-IN-BY-THE-IMAGE-BUILD /web/security-headers.conf

FROM ${NGINX_IMAGE} AS runtime
ARG REVISION=unknown
ARG SOURCE=https://github.com/akulebyakin/bsc-diploma-query-optimizer
LABEL org.opencontainers.image.title="qopt-web" \
      org.opencontainers.image.source="${SOURCE}" \
      org.opencontainers.image.revision="${REVISION}"
# Origin of Keycloak, allowed as a form target in the content security policy: sign-out posts to /logout, which
# redirects to Keycloak's end-session endpoint. Empty = same origin only.
ENV QOPT_KEYCLOAK_ORIGIN=""
# The rendered templates go to /tmp, not /etc/nginx/conf.d, so that the root file system can be read-only.
ENV NGINX_ENVSUBST_OUTPUT_DIR=/tmp
# Alpine security updates on top of the pinned base (same reason as docker/java-service.Dockerfile: Trivy run
# 47006614567 of 2026-12-03, busybox and openssl fixed in the Alpine repository but not yet in the base image).
# nginx itself is left out (--ignore nginx): it comes from nginx.org, and without the flag apk replaces it with Alpine's
# package of the same version, which has another layout (no /etc/nginx/conf.d) and broke the build.
# Unprivileged: no "user" directive, pid file in /tmp, cache writable by nginx (uid 101). nginx.conf moves the
# temporary files to /tmp, so with a read-only root file system the compose files mount a tmpfs on /tmp only.
# nginx logs: the base image links /var/log/nginx/access.log to /dev/stdout and error.log to /dev/stderr, so the
# container logs (and Alloy) get them; nothing is written inside the container.
RUN --mount=type=secret,id=extra_ca,required=false \
    set -eu; \
    if [ -s /run/secrets/extra_ca ]; then \
      cat /etc/ssl/certs/ca-certificates.crt /run/secrets/extra_ca > /tmp/apk-ca.pem; \
      export SSL_CERT_FILE=/tmp/apk-ca.pem; \
    fi; \
    apk upgrade --no-cache --ignore nginx; \
    rm -f /tmp/apk-ca.pem; \
    test -L /var/log/nginx/access.log && test -L /var/log/nginx/error.log; \
    sed -i -e '/^user /d' -e 's,^pid .*,pid /tmp/nginx.pid;,' /etc/nginx/nginx.conf \
 && chown -R 101:0 /var/cache/nginx \
 && chmod -R g+w /var/cache/nginx
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /web/security-headers.conf /etc/nginx/snippets/security-headers.conf
COPY nginx/csp.conf.template /etc/nginx/templates/csp.conf.template
COPY --from=build /web/dist /usr/share/nginx/html
USER 101:101
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=3s --start-period=10s --retries=3 \
  CMD wget -q -O /dev/null http://127.0.0.1:8080/healthz || exit 1
