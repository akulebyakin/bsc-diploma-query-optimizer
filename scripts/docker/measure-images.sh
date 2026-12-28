#!/usr/bin/env bash
# Measures the container images and the stack for the containerization criterion (docs/containerization/metrics.md).
# Every number in metrics.md comes from a run of this script; the raw output stays under docs/containerization/metrics/.
#
# Phases (PHASES, default "build sizes start"):
#   build  per image (qopt-migrate, qopt-api, qopt-ingest, qopt-worker, qopt-web), on a copy of the working tree:
#          cold   - `docker builder prune -af` (drops the whole BuildKit cache of this Docker host, the Maven and npm
#                   cache mounts included), then `docker build --no-cache`; base images are already present locally
#          warm   - the same build again, nothing changed (every layer from the cache)
#          change - one comment line appended to one source file, then built again: the usual edit-and-rebuild cycle
#                   (Maven and npm caches warm, source layers rebuilt); tagged qopt-<module>:measure-change, removed
#          unopt  - the build stage alone (`--target build`): JDK or Node with sources and build output, as a
#                   single-stage image would ship it. Built only for the size comparison, never used by compose.
#   sizes  size of every platform image and its unoptimized variant (`docker image inspect` and `docker save | gzip`),
#          and of the official images of the compose files
#   start  cold start of docker-compose.yml with fresh volumes under its own project name: time from
#          `docker compose up -d --no-build` until qopt-migrate has exited 0 and every other service is healthy;
#          `docker stats` after IDLE_SECONDS; a short load (LOAD_REQUESTS ingest batches and as many page and API
#          requests through the reverse proxy, 8 in parallel) with `docker stats` sampled during it and right after.
#          With WITH_OBSERVABILITY=1 (default) a second cold start of the stack plus docker-compose.observability.yml.
#
# Images are tagged like scripts/docker/build-images.sh (<module>:<12-character SHA>[-dirty]). Secrets are generated
# into a private temporary folder (scripts/docker/generate-env.sh) and never written to OUT_DIR.
#
# Environment (all optional):
#   OUT_DIR            raw output (default docs/containerization/metrics/<date>-<sha>)
#   PHASES             phases to run (default "build sizes start")
#   MODULES            images to build (default "qopt-migrate qopt-api qopt-ingest qopt-worker qopt-web")
#   DOCKER_BUILD_ARGS  extra `docker build` arguments, split on spaces (proxy settings, --secret for a proxy CA)
#   BUILD_MAVEN_OPTS   MAVEN_OPTS of the Java build stage as one argument (see build-images.sh)
#   IDLE_SECONDS       idle time before docker stats (default 60)
#   LOAD_REQUESTS      requests of each kind in the load step (default 500)
#   WAIT_SECONDS       health timeout of a cold start (default 600)
#   WITH_OBSERVABILITY 1 = also measure the stack with the observability include (default 1)
#   STACKS             stacks of the start phase (default "app observability"; "observability" alone reruns that one)
#   QOPT_IMAGE_TAG     tag of the images to start (default: the tag of this checkout, as above)
#   PORT_BASE          host ports base+0 proxy, +1 Keycloak, +2 PostgreSQL, +3..+5 Prometheus, Alertmanager, Grafana
#                      (default 19088)
# Needs Docker with BuildKit and Compose, git, curl, openssl.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

for tool in docker git curl openssl; do
  command -v "$tool" >/dev/null || { echo "missing tool: $tool" >&2; exit 2; }
done

revision="$(git rev-parse HEAD)"
tag="$(git rev-parse --short=12 HEAD)"
dirty=no
if [[ -n "$(git status --porcelain)" ]]; then tag="${tag}-dirty"; dirty=yes; fi
tag="${QOPT_IMAGE_TAG:-$tag}"
STACKS="${STACKS:-app observability}"
today="$(TZ=Europe/Belgrade date +%F)"
OUT_DIR="${OUT_DIR:-$ROOT/docs/containerization/metrics/${today}-${tag}}"
PHASES="${PHASES:-build sizes start}"
MODULES="${MODULES:-qopt-migrate qopt-api qopt-ingest qopt-worker qopt-web}"
IDLE_SECONDS="${IDLE_SECONDS:-60}"
LOAD_REQUESTS="${LOAD_REQUESTS:-500}"
WAIT_SECONDS="${WAIT_SECONDS:-600}"
WITH_OBSERVABILITY="${WITH_OBSERVABILITY:-1}"
base="${PORT_BASE:-19088}"
read -r -a EXTRA <<<"${DOCKER_BUILD_ARGS:-}"
JAVA_EXTRA=()
if [[ -n "${BUILD_MAVEN_OPTS:-}" ]]; then JAVA_EXTRA=(--build-arg "MAVEN_OPTS=${BUILD_MAVEN_OPTS}"); fi

mkdir -p "$OUT_DIR"
# a later run into the same folder (e.g. STACKS=observability) keeps the first env.txt
env_file="$OUT_DIR/env.txt"
[[ -e "$env_file" ]] && env_file="$OUT_DIR/env-$(TZ=Europe/Belgrade date +%H%M%S).txt"
work="$(mktemp -d)"
chmod 700 "$work"
project=""
compose_files=()
cleanup() {
  local code=$?
  if [[ -n "$project" ]]; then stack_down; fi
  rm -rf "$work"
  exit "$code"
}
trap cleanup EXIT

now() { date +%s.%N; }
elapsed() { awk -v a="$1" -v b="$2" 'BEGIN { printf "%.1f", b - a }'; }
log() { printf '[%s] %s\n' "$(TZ=Europe/Belgrade date +%T)" "$*" | tee -a "$OUT_DIR/run.log"; }

# ---------------------------------------------------------------- environment
{
  echo "date_europe_belgrade=$(TZ=Europe/Belgrade date '+%F %T %Z')"
  echo "commit=$revision"
  echo "working_tree_dirty=$dirty"
  echo "image_tag=$tag"
  echo "phases=$PHASES"
  echo "stacks=$STACKS"
  echo "host_kernel=$(uname -sr)"
  echo "host_arch=$(uname -m)"
  echo "host_cpus=$(nproc)"
  echo "host_memory=$(awk '/MemTotal/ { printf "%.1f GiB", $2 / 1048576 }' /proc/meminfo)"
  echo "host_cpu_model=$(awk -F': ' '/model name/ { print $2; exit }' /proc/cpuinfo)"
  echo "docker_client=$(docker version --format '{{.Client.Version}}')"
  echo "docker_server=$(docker version --format '{{.Server.Version}}')"
  echo "docker_compose=$(docker compose version --short)"
  docker info --format 'docker_storage_driver={{.Driver}}
docker_cgroup={{.CgroupDriver}} v{{.CgroupVersion}}
docker_cpus={{.NCPU}}
docker_memory={{.MemTotal}}'
  echo "idle_seconds=$IDLE_SECONDS"
  echo "load_requests=$LOAD_REQUESTS"
} > "$env_file"
log "output: $OUT_DIR"

# ---------------------------------------------------------------- build
build_cmd() {  # module image-tag [extra docker build args...]
  local module="$1" image="$2"; shift 2
  if [[ "$module" == qopt-web ]]; then
    docker build ${EXTRA[@]+"${EXTRA[@]}"} "$@" --build-arg REVISION="$revision" -t "$image" "$work/src/qopt-web"
  else
    local target=service
    [[ "$module" == qopt-migrate ]] && target=job
    docker build ${EXTRA[@]+"${EXTRA[@]}"} ${JAVA_EXTRA[@]+"${JAVA_EXTRA[@]}"} -f "$work/src/docker/java-service.Dockerfile" --target "$target" \
      --build-arg MODULE="$module" --build-arg REVISION="$revision" "$@" -t "$image" "$work/src"
  fi
}

timed_build() {  # kind module image [args...]
  local kind="$1" module="$2" image="$3"; shift 3
  local t0 t1
  t0="$(now)"
  if ! build_cmd "$module" "$image" "$@" > "$work/build-${module}-${kind}.log" 2>&1; then
    tail -n 40 "$work/build-${module}-${kind}.log" >&2
    log "build failed: $module $kind"
    exit 1
  fi
  t1="$(now)"
  printf '%s\t%s\t%s\n' "$module" "$kind" "$(elapsed "$t0" "$t1")" >> "$OUT_DIR/build-times.tsv"
  log "built $module ($kind) in $(elapsed "$t0" "$t1") s"
}

change_file() {  # the source file that the "change" build edits
  if [[ "$1" == qopt-web ]]; then echo "qopt-web/src/main.tsx"; else
    (cd "$work/src" && find "$1/src/main/java" -name '*.java' | LC_ALL=C sort | head -n 1); fi
}

if [[ " $PHASES " == *" build "* ]]; then
  log "copying the working tree (tracked and untracked, not ignored files)"
  mkdir -p "$work/src"
  git ls-files -z --cached --others --exclude-standard |
    tar --null --ignore-failed-read -T - -cf - 2>/dev/null | tar -xf - -C "$work/src"
  printf 'module\tkind\tseconds\n' > "$OUT_DIR/build-times.tsv"
  for module in $MODULES; do
    log "cold build of $module: pruning the BuildKit cache"
    docker builder prune -af > /dev/null
    timed_build cold "$module" "${module}:${tag}" --no-cache
    timed_build warm "$module" "${module}:${tag}"
    file="$(change_file "$module")"
    cp "$work/src/$file" "$work/changed.bak"
    printf '\n// measure-images.sh: one changed line\n' >> "$work/src/$file"
    timed_build change "$module" "${module}:measure-change"
    cp "$work/changed.bak" "$work/src/$file"
    docker image rm "${module}:measure-change" > /dev/null
    printf '%s\tchanged_file\t%s\n' "$module" "$file" >> "$OUT_DIR/build-notes.tsv"
    timed_build unopt "$module" "${module}:unoptimized-build-stage" --target build
  done
fi

# ---------------------------------------------------------------- sizes
official_images() {
  cat docker-compose.yml deploy/compose.observability.yml |
    sed -n 's/^    image: \([a-z][^$]*\)$/\1/p' | sort -u
}

if [[ " $PHASES " == *" sizes "* ]]; then
  log "image sizes"
  printf 'image\tkind\tsize_bytes\tsize_mb\tsave_gzip_bytes\tsave_gzip_mb\tlayers\n' > "$OUT_DIR/sizes.tsv"
  size_row() {  # image kind
    local image="$1" kind="$2" bytes gz layers
    if ! docker image inspect "$image" > /dev/null 2>&1; then
      printf '%s\t%s\tnot present\t\t\t\t\n' "$image" "$kind" >> "$OUT_DIR/sizes.tsv"; return
    fi
    bytes="$(docker image inspect -f '{{.Size}}' "$image")"
    layers="$(docker image inspect -f '{{len .RootFS.Layers}}' "$image")"
    gz="$(docker save "$image" | gzip -c | wc -c)"
    printf '%s\t%s\t%s\t%.1f\t%s\t%.1f\t%s\n' "$image" "$kind" "$bytes" "$(awk -v b="$bytes" 'BEGIN{print b/1e6}')" \
      "$gz" "$(awk -v b="$gz" 'BEGIN{print b/1e6}')" "$layers" >> "$OUT_DIR/sizes.tsv"
  }
  for module in qopt-migrate qopt-api qopt-ingest qopt-worker qopt-web; do
    size_row "${module}:${tag}" platform
    size_row "${module}:unoptimized-build-stage" unoptimized
  done
  for image in eclipse-temurin:25.0.5.1_2-jre-alpine eclipse-temurin:25.0.5.1_2-jdk nginx:1.30.8-alpine-slim \
    node:22.23.5-alpine; do
    size_row "$image" base
  done
  while read -r image; do size_row "$image" official; done < <(official_images)
  docker image ls --format '{{.Repository}}:{{.Tag}}\t{{.Size}}' > "$OUT_DIR/docker-image-ls.txt"
fi

# ---------------------------------------------------------------- start
compose() { docker compose --env-file "$work/.env" -p "$project" "${compose_files[@]}" "$@"; }
stack_down() { compose down -v --remove-orphans > /dev/null 2>&1 || true; project=""; }

stats() {  # file
  docker stats --no-stream --format '{{.Name}}\t{{.MemUsage}}\t{{.MemPerc}}\t{{.CPUPerc}}' $(compose ps -q) |
    sed "s/^${project}-//; s/-1\t/\t/" | LC_ALL=C sort > "$1"
}

cold_start() {  # label, compose files...
  local label="$1"; shift
  compose_files=()
  for f in "$@"; do compose_files+=(-f "$f"); done
  project="qopt-measure-$$-${label}"
  rm -rf "$work/snapshots" && mkdir -p "$work/snapshots" && chmod 755 "$work/snapshots"
  printf '0000000000:measure-images-placeholder\n' > "$work/telegram-token" && chmod 0444 "$work/telegram-token"
  {
    scripts/docker/generate-env.sh
    echo "QOPT_IMAGE_TAG=$tag"
    echo "QOPT_HTTP_PORT=$base"
    echo "QOPT_PUBLIC_URL=http://localhost:$base"
    echo "KC_HTTP_PORT=$((base + 1))"
    echo "KC_HOSTNAME=http://localhost:$((base + 1))"
    echo "QOPT_DB_HOST_PORT=$((base + 2))"
    echo "PROMETHEUS_PORT=$((base + 3))"
    echo "ALERTMANAGER_PORT=$((base + 4))"
    echo "GRAFANA_PORT=$((base + 5))"
    echo "QOPT_SNAPSHOT_HOST_DIR=$work/snapshots"
    echo "TELEGRAM_BOT_TOKEN_FILE=$work/telegram-token"
  } > "$work/.env"
  chmod 600 "$work/.env"

  # every image present before the clock starts: the cold start measures start-up, not downloads
  while read -r image; do
    docker image inspect "$image" > /dev/null 2>&1 || docker pull -q "$image" > /dev/null
  done < <(compose config --images)

  local services t0 t_ready
  mapfile -t services < <(compose config --services)
  declare -A ready=()
  log "cold start ($label): ${#services[@]} services, fresh volumes, project $project"
  t0="$(now)"
  # `up -d` itself waits for the depends_on conditions before it starts the dependants, so it runs in the background
  # and the services are polled from the first second
  compose up -d --no-build > "$work/up-${label}.log" 2>&1 &
  local up_pid=$! t_up=""
  local deadline=$((SECONDS + WAIT_SECONDS))
  local pending=()
  while (( ${#ready[@]} < ${#services[@]} )); do
    pending=()
    for service in "${services[@]}"; do
      [[ -n "${ready[$service]:-}" ]] && continue
      pending+=("$service")
      id="$(compose ps -aq "$service")"
      [[ -n "$id" ]] || continue
      state="$(docker inspect -f '{{.State.Status}} {{.State.ExitCode}} {{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' "$id")"
      case "$state" in
        "exited 0 "*) [[ "$service" == qopt-migrate ]] && ready[$service]="$(elapsed "$t0" "$(now)")" ;;
        exited*) log "$service exited: $state"; compose logs --tail 30 "$service" >&2; exit 1 ;;
        "running 0 healthy") ready[$service]="$(elapsed "$t0" "$(now)")" ;;
      esac
    done
    if [[ -z "$t_up" ]] && ! kill -0 "$up_pid" 2>/dev/null; then
      if ! wait "$up_pid"; then log "docker compose up failed"; cat "$work/up-${label}.log" >&2; exit 1; fi
      t_up="$(elapsed "$t0" "$(now)")"
    fi
    if (( SECONDS > deadline )); then
      log "not ready after ${WAIT_SECONDS}s: ${pending[*]}"; compose ps >&2
      for service in "${pending[@]}"; do compose logs --tail 20 "$service" >&2; done
      exit 1
    fi
    sleep 1
  done
  t_ready="$(elapsed "$t0" "$(now)")"
  wait "$up_pid" 2>/dev/null || true
  {
    printf 'service\tseconds_until_ready\n'
    for service in "${services[@]}"; do printf '%s\t%s\n' "$service" "${ready[$service]}"; done | sort -t$'\t' -k2 -n
    printf 'ALL\t%s\n' "$t_ready"
    printf '# docker compose up -d returned after %s s\n' "${t_up:-(after the last service)}"
  } > "$OUT_DIR/cold-start-${label}.tsv"
  log "cold start ($label): every service ready after ${t_ready} s"

  log "idle ${IDLE_SECONDS} s"
  sleep "$IDLE_SECONDS"
  stats "$OUT_DIR/stats-idle-${label}.tsv"
}

load() {  # label
  local label="$1" key project_id now_ms batch url t0 t1 sampler
  set -a; . "$work/.env"; set +a
  key="$(openssl rand -base64 32 | tr '+/' '-_' | tr -d '=\n')"
  project_id="$(compose exec -T -e PGPASSWORD="$QOPT_DB_API_PASSWORD" postgres \
    psql -h 127.0.0.1 -U qopt_api -d qopt -tA -v ON_ERROR_STOP=1 -v key="$key" -v hint="${key: -4}" <<'SQL' | head -n1
INSERT INTO project (name, token_sha256, token_hint)
VALUES ('measure-images', sha256(convert_to(:'key', 'UTF8')), :'hint') RETURNING id;
SQL
)"
  now_ms=$(( $(date +%s) * 1000 ))
  batch="$work/batch.json"
  cat > "$batch" <<JSON
{"protocolVersion":1,"appName":"measure-images","collectorVersion":"0.1.0","sentAtEpochMillis":$now_ms,
 "droppedEvents":0,"statements":[{"requestId":"measure-1","endpoint":"GET /owners",
 "startedAtEpochMillis":$((now_ms - 500)),"durationNanos":412000,
 "sql":"select v1_0.pet_id,v1_0.id from visits v1_0 where v1_0.pet_id=?",
 "params":[{"index":1,"jdbcType":"INTEGER","isNull":false,"length":"NOT_APPLICABLE",
            "leadingWildcard":false,"trailingWildcard":false}],
 "location":{"className":"org.example.OwnerController","methodName":"find","lineNumber":112},
 "batchSize":1,"success":true}]}
JSON
  printf 'header = "Authorization: Bearer %s"\n' "$key" > "$work/curl-auth"
  chmod 600 "$work/curl-auth"
  url="http://localhost:$base"
  ( while :; do
      docker stats --no-stream --format '{{.Name}}\t{{.MemUsage}}\t{{.CPUPerc}}' $(compose ps -q) | sed "s/^${project}-//; s/-1\t/\t/"
      sleep 2
    done > "$OUT_DIR/stats-load-samples-${label}.tsv" 2>/dev/null ) &
  sampler=$!
  log "load ($label): project $project_id, $LOAD_REQUESTS ingest batches, $LOAD_REQUESTS SPA and $LOAD_REQUESTS API requests"
  t0="$(now)"
  {
    seq "$LOAD_REQUESTS" | xargs -P 8 -I{} curl -s -o /dev/null -w 'ingest %{http_code}\n' -K "$work/curl-auth" \
      -H 'Content-Type: application/json' --data-binary "@$batch" "$url/api/v1/ingest/batches"
    seq "$LOAD_REQUESTS" | xargs -P 8 -I{} curl -s -o /dev/null -w 'spa %{http_code}\n' "$url/projects/1/problems"
    seq "$LOAD_REQUESTS" | xargs -P 8 -I{} curl -s -o /dev/null -w 'api %{http_code}\n' "$url/api/v1/session"
  } | sort | uniq -c | awk '{ print $2 "\t" $3 "\t" $1 }' > "$OUT_DIR/load-${label}.tsv"
  t1="$(now)"
  stats "$OUT_DIR/stats-after-load-${label}.tsv"
  kill "$sampler" 2>/dev/null || true
  wait "$sampler" 2>/dev/null || true
  printf 'total\tseconds\t%s\n' "$(elapsed "$t0" "$t1")" >> "$OUT_DIR/load-${label}.tsv"
  log "load ($label): $(elapsed "$t0" "$t1") s; $(tr '\t\n' ' ;' < "$OUT_DIR/load-${label}.tsv")"
}

if [[ " $PHASES " == *" start "* ]]; then
  if [[ " $STACKS " == *" app "* ]]; then
    cold_start app docker-compose.yml
    load app
    stack_down
  fi
  if [[ "$WITH_OBSERVABILITY" == 1 && " $STACKS " == *" observability "* ]]; then
    cold_start observability docker-compose.yml docker-compose.observability.yml
    stack_down
  fi
fi

log "done"
