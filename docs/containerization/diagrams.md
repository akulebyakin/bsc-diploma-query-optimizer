# Diagrams

Level: System. The C4 container view with the data flows of each service is
[`docs/backend/architecture.md`](../backend/architecture.md) section 3; the diagrams here add the container view
(networks, ports, volumes) and the image pipeline. Sources: the compose files, `.github/workflows/deploy.yml`,
`.github/workflows/rollback.yml`, `.github/workflows/ci.yml` (job `image-scan`).

## 1. Containers, networks and ports (local stack with observability)

Arrows are connections (client → server) with the container port. Dotted boxes are the four named networks
([`containers.md`](containers.md) section 2). Only the ports marked "host" are published, and only on `127.0.0.1`.
In production the `proxy` box is Coolify's Traefik with TLS on 443 and nothing is published.

```mermaid
flowchart LR
    browser["Browser"]
    collector["Collector starter<br/>(target application)"]
    sock[/"Docker socket<br/>/var/run/docker.sock"/]
    snaps[/"Snapshot folder<br/>(host, read-only)"/]

    subgraph frontend["network frontend"]
        proxy["proxy: Traefik<br/>host 127.0.0.1:8088"]
        web["qopt-web: nginx :8080"]
        kc["keycloak :8080, mgmt :9000<br/>host 127.0.0.1:8180"]
        graf["grafana :3000<br/>host 127.0.0.1:3000"]
    end
    subgraph backend["network backend"]
        kafka[["kafka :9092 (KRaft)"]]
    end
    subgraph services["on frontend, backend, data, observability"]
        api["qopt-api :8080, mgmt :8081"]
        ingest["qopt-ingest :8080, mgmt :8081"]
    end
    worker["qopt-worker :8081<br/>(backend, data, observability)"]
    subgraph data["network data"]
        pg[("postgres :5432<br/>host 127.0.0.1:55433")]
        redis[("redis :6379")]
        migrate["qopt-migrate (job)"]
    end
    subgraph observability["network observability"]
        prom["prometheus :9090"]
        am["alertmanager :9093"]
        loki["loki :3100"]
        alloy["alloy :12345"]
        exporter["postgres-exporter :9187"]
    end
    replay[("replay container per job<br/>postgres:18.0, default bridge,<br/>1 GB, 2 CPUs")]

    browser -->|"HTTP 8088"| proxy
    browser -->|"sign-in 8180"| kc
    collector -->|"POST /api/v1/ingest"| proxy
    proxy -->|"/ :8080"| web
    proxy -->|"/api, /oauth2, /login, /logout :8080"| api
    proxy -->|"/api/v1/ingest :8080"| ingest

    migrate -->|"Flyway, app_admin"| pg
    api -->|"JPA, qopt_api"| pg
    ingest -->|"JDBC, qopt_ingest"| pg
    worker -->|"JDBC, qopt_worker"| pg
    kc -->|"database keycloak"| pg
    api --> redis
    ingest --> redis
    api -->|"back channel :8080"| kc
    graf -->|"OAuth back channel"| kc

    api <-->|"events"| kafka
    ingest -->|"ingest.batch-received"| kafka
    kafka -->|"consume"| worker
    worker -->|"*.completed"| kafka

    worker -->|"start, stop"| sock
    sock -.-> replay
    worker -->|"JDBC via host gateway"| replay
    api -.->|"read"| snaps
    worker -.->|"read, pg_restore"| snaps

    prom -->|":8081/actuator/prometheus"| api
    prom --> ingest
    prom --> worker
    prom --> exporter
    exporter -->|"qopt_monitor"| pg
    prom --> am
    alloy -->|"read-only, container logs"| sock
    alloy -->|"push"| loki
    graf --> prom
    graf --> loki
```

## 2. Build, push and deployment of the images

One Dockerfile for the four Java modules (`docker/java-service.Dockerfile`, build argument `MODULE`, target `service`
or `job`) and one for the SPA (`qopt-web/Dockerfile`). Tags are the 12-character commit SHA and `main`; there is no
`latest` tag. Rollback deploys an earlier SHA tag; the clean-up script keeps `main` and the newest SHA tags.

```mermaid
flowchart TB
    push["push to main"] --> ci["workflow ci<br/>(java, web, api-docs, system, observability, ...)"]
    ci -->|"failure or cancelled"| stop["no image push, no deployment"]
    ci -->|"success"| build["deploy.yml, job images:<br/>scripts/docker/build-images.sh<br/>IMAGE_PREFIX=ghcr.io/owner/"]
    build --> b1["qopt-api, qopt-ingest, qopt-worker<br/>java-service.Dockerfile, target service"]
    build --> b2["qopt-migrate<br/>java-service.Dockerfile, target job"]
    build --> b3["qopt-web<br/>qopt-web/Dockerfile"]
    b1 --> tag["docker tag: SHA and main"]
    b2 --> tag
    b3 --> tag
    tag --> ghcr[("ghcr.io/owner/qopt-module<br/>:SHA (immutable), :main (moves)")]
    ghcr --> deploy["deploy.yml, job deploy:<br/>Coolify API: IMAGE_TAG = SHA, deploy"]
    deploy --> vm["Hetzner VM: Coolify pulls the SHA tags,<br/>runs deploy/compose.prod.yml"]
    vm --> smoke["scripts/deploy/smoke-check.sh"]
    rollback["rollback.yml (manual, input sha)"] -->|"checks the five SHA images exist"| deploy
    nightly["ci nightly: job image-scan<br/>scripts/ci/scan-images.sh (Trivy)"] -.->|"builds and scans the same Dockerfiles"| tag
    cleanup["cleanup-images.yml, weekly<br/>(scripts/docker/cleanup-ghcr.sh, dry run until enabled)"] -.->|"deletes old SHA-only versions,<br/>keeps main and the newest N"| ghcr
```

In the `system` job of `ci` the same `build-images.sh` builds the images locally for the Playwright system test; they
are not pushed from there.

State on 2026-12-07 ([`deployment.md`](../backend/deployment.md) section 11.8): the platform runs on the VM; the
first deployment was started by hand through the Coolify API. The first pipeline run (`deploy.yml` 47737442251)
deployed but failed its smoke check before the label `traefik.docker.network` existed
([`containers.md`](containers.md) section 2); the next one (`deploy.yml` 47778424212, commit `26f8d3b`) is green up
to the smoke check.
