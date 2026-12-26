# syntax=docker/dockerfile:1
# One image definition for every Spring Boot module of the platform (ADR 0025, docs/backend/deployment.md).
#
#   docker build -f docker/java-service.Dockerfile --build-arg MODULE=qopt-api --build-arg REVISION=$(git rev-parse HEAD) .
#   docker build -f docker/java-service.Dockerfile --build-arg MODULE=qopt-migrate --target job .
#
# Targets: "service" (default) for long-running services, with a health check on the management port;
# "job" for qopt-migrate, which applies the migrations and exits, so it has no health check.
# The build context is the repository root (see .dockerignore). Tests are skipped here because CI runs them.
#
# Builds behind a TLS-intercepting proxy: pass the proxy CA as a build secret (never stored in a layer) and the proxy
# settings for Maven, e.g. --secret id=extra_ca,src=ca.crt --build-arg MAVEN_OPTS="-Dhttps.proxyHost=... -Dhttps.proxyPort=...".

ARG JDK_IMAGE=eclipse-temurin:25.0.5.1_2-jdk
ARG JRE_IMAGE=eclipse-temurin:25.0.5.1_2-jre-alpine

FROM ${JDK_IMAGE} AS build
ARG MODULE
ARG MAVEN_OPTS=""
WORKDIR /src
COPY . .
# qopt-migrate keeps its plain jar as the main artifact and puts the executable jar under the classifier "exec"
# (other modules depend on its migrations); the services repackage their main jar. Either way exactly one executable
# jar is taken and split into the layers of Spring Boot (dependencies, loader, snapshot dependencies, application).
RUN --mount=type=cache,target=/root/.m2 \
    --mount=type=secret,id=extra_ca,required=false \
    set -eu; \
    if [ -z "${MODULE:-}" ] || [ ! -f "${MODULE}/pom.xml" ]; then \
      echo "build argument MODULE must name a Maven module, got '${MODULE:-}'" >&2; exit 1; \
    fi; \
    if [ -s /run/secrets/extra_ca ]; then \
      cp /run/secrets/extra_ca /usr/local/share/ca-certificates/extra-ca.crt && update-ca-certificates >/dev/null; \
      awk '/BEGIN CERTIFICATE/{n++} n{print > ("/tmp/extra-ca-" n ".pem")}' /run/secrets/extra_ca; \
      for c in /tmp/extra-ca-*.pem; do \
        keytool -importcert -noprompt -cacerts -storepass changeit -alias "$(basename "$c" .pem)" -file "$c" >/dev/null; \
      done; \
    fi; \
    ./mvnw -B -ntp -pl "${MODULE}" -am -DskipTests package; \
    jar="$(ls "${MODULE}"/target/*-exec.jar 2>/dev/null || true)"; \
    if [ -z "${jar}" ]; then \
      jar="$(ls "${MODULE}"/target/*.jar | grep -v -e '-sources\.jar$' -e '-javadoc\.jar$' -e '-tests\.jar$' -e '-plain\.jar$')"; \
    fi; \
    if [ "$(printf '%s\n' "${jar}" | wc -l)" -ne 1 ]; then echo "expected one executable jar, found: ${jar}" >&2; exit 1; fi; \
    mkdir -p /extract && cp "${jar}" /extract/app.jar; \
    cd /extract && java -Djarmode=tools -jar app.jar extract --layers --destination layers && rm app.jar; \
    mkdir -p layers/dependencies layers/spring-boot-loader layers/snapshot-dependencies layers/application

FROM ${JRE_IMAGE} AS runtime
ARG MODULE
ARG REVISION=unknown
ARG SOURCE=https://github.com/akulebyakin/bsc-diploma-query-optimizer
LABEL org.opencontainers.image.title="${MODULE}" \
      org.opencontainers.image.source="${SOURCE}" \
      org.opencontainers.image.revision="${REVISION}"
# Alpine security updates on top of the pinned base. The base tag is rebuilt upstream only from time to time; the
# nightly Trivy scan of 2026-12-03 (run 47006614567) failed on busybox CVE-2026-140044 and openssl CVE-2026-107494 and
# CVE-2026-124709, fixed in the Alpine 3.24 repository but not yet in the base image. The upgrade makes the runtime
# layer depend on the day of the build; the image label "revision" and the scan of each built image keep it traceable.
# The folder of uploaded database copies belongs to the user of the services: a new volume takes its owner from it.
# Behind a TLS-intercepting proxy apk trusts the proxy CA from the build secret for this command only.
RUN --mount=type=secret,id=extra_ca,required=false \
    set -eu; \
    if [ -s /run/secrets/extra_ca ]; then \
      cat /etc/ssl/certs/ca-certificates.crt /run/secrets/extra_ca > /tmp/apk-ca.pem; \
      export SSL_CERT_FILE=/tmp/apk-ca.pem; \
    fi; \
    apk upgrade --no-cache; \
    rm -f /tmp/apk-ca.pem; \
    addgroup -S -g 10001 qopt && adduser -S -D -H -u 10001 -G qopt -h /app qopt; \
    install -d -o qopt -g qopt -m 0750 /srv/qopt/snapshot-uploads
WORKDIR /app
# least to most frequently changed, so that a code change replaces only the last layer
COPY --from=build /extract/layers/dependencies/ ./
COPY --from=build /extract/layers/spring-boot-loader/ ./
COPY --from=build /extract/layers/snapshot-dependencies/ ./
COPY --from=build /extract/layers/application/ ./
# heap as a share of the container memory limit (limits are set in the compose files); 50 %, because metaspace, code
# cache and native memory of qopt-api took 300 MB and more under load (docs/testing/load/README.md, step B17): at 75 %
# the kernel killed the container at its limit
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=50.0 -XX:+ExitOnOutOfMemoryError"
USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/app.jar"]

FROM runtime AS job
HEALTHCHECK NONE

FROM runtime AS service
# Actuator on the management port (docs/backend/observability.md); both can be overridden at run time.
ARG MANAGEMENT_PORT=8081
ENV MANAGEMENT_PORT=${MANAGEMENT_PORT} \
    HEALTHCHECK_PATH=/actuator/health
EXPOSE 8080 ${MANAGEMENT_PORT}
HEALTHCHECK --interval=15s --timeout=5s --start-period=90s --retries=3 \
  CMD wget -q -O /dev/null "http://127.0.0.1:${MANAGEMENT_PORT}${HEALTHCHECK_PATH}" || exit 1
