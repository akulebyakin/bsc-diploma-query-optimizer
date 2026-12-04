# Minimum RAM and CPU

Level: System. Derived from three inputs, each with its source: the memory and CPU **limits** of the compose files
([`containers.md`](containers.md)), the **measured** usage of 2026-12-03 ([`metrics.md`](metrics.md) section 5), and
the **estimate** for the 8 GB VM in [`architecture.md`](../backend/architecture.md) section 12. The limits are the safe
basis: a container is killed by the kernel when it reaches its memory limit, so the host must be able to give every
running container its limit at the same time; measured usage shows how much head-room that leaves.

## 1. Memory per scenario

| Scenario | Containers | Measured (MiB) | Sum of limits (MiB) |
|---|---|---|---|
| A. App stack (`docker-compose.yml`) | 9 running + `qopt-migrate` while it runs | 1,930 idle; 2,050 after the short load | 4,288 (+384 for `qopt-migrate` at start) |
| B. A plus one verification | + replay container | replay not measured | 4,288 + 1,024 (`QOPT_REPLAY_MEMORY=1GB`) = 5,312 |
| C. B plus observability | + 6 observability containers | 2,183 idle without a replay | 5,312 + 928 = 6,240 |
| Production (Hetzner VM, `deploy/compose.prod.yml`) | C without the local proxy, plus Coolify | not measured (nothing deployed) | 6,240 − 256 = 5,984, plus Coolify |

The replay container's limit is used as its size because its usage was not measured; PostgreSQL uses shared buffers and
page cache up to that limit during a restore.

## 2. Developer machine

| | Minimum | Recommended |
|---|---|---|
| Memory available to Docker (Docker Desktop or colima VM, or the Linux host) | **6.5 GB**: scenario C fits its limits (6.1 GiB) | 8 GB |
| Host RAM | **12 GB** (Docker 6.5 GB plus IDE, browser and `./mvnw` builds; that share is an estimate, not measured) | 16 GB |
| Logical CPUs | **4** (the measured host: stack ready in 62-68 s) | 6-8 |
| Free disk | **15 GB** (images: 4.7 GB official + about 0.9 GB own with the shared Java base counted once, `sizes.tsv`; plus BuildKit cache, Maven and npm caches and volumes, not measured) | 30 GB |

Notes:
- Without observability and without verifications (scenario A), Docker needs 4.6 GiB of limits (4,672 MiB with `qopt-migrate`); 8 GB of host RAM is
  then the floor, with little left for an IDE. Measured usage (about 2 GB) is well below the limits, so the stack starts
  on smaller machines too, but a burst can then run into the kernel's limit instead of the container's.
- CPU: the platform is almost idle at rest (8.7 % of one core for all app containers together in the idle sample). A
  verification gives its replay container up to 2.0 CPUs (`QOPT_REPLAY_CPUS`); with fewer than 4 logical CPUs the
  measured runs compete with the other containers and the verdicts get noisier (more `INCONCLUSIVE`; see the
  laptop-noise risk in `PLAN.md`). Machines with 2 cores were not tested.
- A cold image build (section 2 of `metrics.md`) runs Maven inside Docker; its memory use was not measured.

## 3. The 8 GB VM

`architecture.md` section 12 estimates: Coolify 0.5-1 GB, PostgreSQL 0.5, Keycloak 0.7, Kafka 0.8, services 1.5, Redis
and observability 1, one replay container 1 GB, so 6.0-6.5 GB of 8 GB. With the current limits the same set is
5,984 MiB (5.8 GiB) plus Coolify (0.5-1 GB by that estimate), so 6.3-6.8 GiB: it fits in 8 GB with about 1.2-1.7 GB
for the operating system and Docker. Measured usage of the same containers (2,165 MiB idle without the local proxy, plus
a 1 GB replay) suggests about 3.1 GiB plus Coolify in practice, but this was measured in the build container, not on the
VM. The VM's CPU count is not recorded in the repository (**UNVERIFIED**); with 2 vCPUs the replay's 2.0 CPU limit
would cover the whole machine.

Not measured: anything on the Hetzner VM; memory during a verification; memory under sustained load (see the B17 load
test, `docs/testing/load/README.md`, for `qopt-api` under 20 clients).
