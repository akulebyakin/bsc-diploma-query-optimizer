# syntax=docker/dockerfile:1
# Monitored application of the project "PetClinic live" (docs/realtime/README.md, section 7): the unchanged Spring
# PetClinic with the collector of this checkout, its database, and a client that opens its pages.
# Context: the repository root. Targets: app, database, visitors.
#
# Behind a TLS-intercepting proxy: --secret id=extra_ca,src=ca.crt --build-arg MAVEN_OPTS="-Dhttps.proxyHost=... ..."
FROM maven:3.9-eclipse-temurin-25 AS build
# the commit of the experiments (docs/experiments/collector-overhead)
ARG PETCLINIC_COMMIT=500158f732419217507c7656904b8e6aa1bcc0d6
ARG MAVEN_OPTS="-Xmx512m"
WORKDIR /src
COPY . qopt
ADD https://github.com/spring-projects/spring-petclinic/archive/${PETCLINIC_COMMIT}.tar.gz petclinic.tar.gz
RUN --mount=type=cache,target=/root/.m2 \
    --mount=type=secret,id=extra_ca,required=false \
    set -eu; \
    if [ -s /run/secrets/extra_ca ]; then \
      awk '/BEGIN CERTIFICATE/{n++} n{print > ("/tmp/ca-" n ".pem")}' /run/secrets/extra_ca; \
      for c in /tmp/ca-*.pem; do \
        keytool -importcert -noprompt -cacerts -storepass changeit -alias "$(basename "$c" .pem)" -file "$c" >/dev/null; \
      done; \
    fi; \
    mvn -q -B -ntp -f qopt/pom.xml -pl qopt-spring-boot4-starter -am install -DskipTests -DskipITs -Djacoco.skip=true; \
    version="$(sed -n '/<parent>/,/<\/parent>/s:.*<version>\(.*\)</version>.*:\1:p' qopt/qopt-spring-boot4-starter/pom.xml)"; \
    mkdir petclinic; tar -xzf petclinic.tar.gz -C petclinic --strip-components=1; \
    sed -i "0,/<dependencies>/s::<dependencies><dependency><groupId>io.github.akulebyakin.qopt</groupId><artifactId>qopt-spring-boot4-starter</artifactId><version>${version}</version></dependency>:" petclinic/pom.xml; \
    mvn -q -B -ntp -f petclinic/pom.xml package -DskipTests -Dcheckstyle.skip -Dspring-javaformat.skip=true; \
    mkdir /out; cp petclinic/target/*.jar /out/app.jar; \
    cp petclinic/src/main/resources/db/postgres/schema.sql /out/1-schema.sql; \
    cp petclinic/src/main/resources/db/postgres/data.sql /out/2-data.sql; \
    cp qopt/bench/petclinic/scale-data.sql /out/3-scale-data.sql

FROM eclipse-temurin:25.0.5.1_2-jre-alpine AS app
RUN addgroup -S -g 10001 petclinic && adduser -S -D -H -u 10001 -G petclinic petclinic
COPY --from=build /out/app.jar /app/app.jar
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=50.0 -XX:+ExitOnOutOfMemoryError"
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]

# 100,010 owners, 299,899 pets, 901,592 visits, the same on every start with an empty volume
FROM postgres:18.0 AS database
COPY --from=build /out/*.sql /docker-entrypoint-initdb.d/

FROM python:3.13-alpine AS visitors
COPY deploy/live-demo/visitors.py /visitors.py
USER 65534:65534
CMD ["python", "-u", "/visitors.py"]
