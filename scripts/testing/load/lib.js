// Shared parts of the k6 scripts of step B17 (docs/testing/load/README.md): configuration from the environment, the
// Bearer token of the Keycloak client qopt-scripts, the collector batches and the guards. Started by run.sh in the
// container grafana/k6; not part of CI.
import http from 'k6/http';
import { fail } from 'k6';

export const BASE = __ENV.BASE_URL;
const TOKEN_URL = __ENV.TOKEN_URL;
const SCRIPTS_SECRET = __ENV.SCRIPTS_CLIENT_SECRET;

// Guards of every profile: they decide pass or fail of a run and where the stress profile breaks. They are guards for
// this local setup, not performance requirements (AGENTS.md: targets stay proposals until measured).
export const GUARD_ERROR_RATE = 0.01;
export const GUARD_P95_MS = 1000;

export const TREND_STATS = ['min', 'med', 'avg', 'p(90)', 'p(95)', 'p(99)', 'max', 'count'];

// Access tokens of the realm live 300 s (deploy/keycloak/realm-qopt.json); a VU takes a new one after 240 s.
const TOKEN_REFRESH_MS = 240 * 1000;

/** A client-credentials token of qopt-scripts; tagged so that it is not counted with the measured endpoints. */
export function fetchToken() {
  const res = http.post(
    TOKEN_URL,
    { grant_type: 'client_credentials', client_id: 'qopt-scripts', client_secret: SCRIPTS_SECRET },
    { tags: { endpoint: 'token' } },
  );
  if (res.status !== 200) fail(`token request: ${res.status} ${res.body}`);
  return { value: res.json('access_token'), at: Date.now() };
}

let vuToken = null;

/** The token of this VU: the one of setup() until it is 240 s old, then a fresh one per VU. */
export function bearer(setupToken) {
  const current = vuToken || setupToken;
  if (Date.now() - current.at > TOKEN_REFRESH_MS) {
    vuToken = fetchToken();
    return `Bearer ${vuToken.value}`;
  }
  return `Bearer ${current.value}`;
}

// ---------------------------------------------------------------------------------------------------------- batches
// The PetClinic-shaped batches of the system test (qopt-web/e2e/system/support/petclinic.ts, the statements and
// counts of qopt-worker's SpikeBatches and PetClinicAnalysisIT): two owner-list requests with 14 and 17 repeated
// visits queries, an owner page with 6, and statements outside a request. 117 statements in four batches.
const OWNERS_SQL =
  'select o1_0.id,o1_0.address,o1_0.city,o1_0.first_name,o1_0.last_name,o1_0.telephone from owners o1_0' +
  ' where o1_0.last_name like ? escape ?';
const PETS_SQL =
  'select p1_0.owner_id,p1_0.id,p1_0.birth_date,p1_0.name,t1_0.id,t1_0.name from pets p1_0' +
  ' left join types t1_0 on t1_0.id=p1_0.type_id where p1_0.owner_id=? order by p1_0.name';
const VISITS_SQL =
  'select v1_0.pet_id,v1_0.id,v1_0.visit_date,v1_0.description from visits v1_0 where v1_0.pet_id=?' +
  ' order by v1_0.visit_date';
const OWNERS_COUNT_SQL = 'select count(o1_0.id) from owners o1_0 where o1_0.last_name like ? escape ?';
const OWNER_BY_ID_SQL =
  'select o1_0.id,o1_0.address,o1_0.city,o1_0.first_name,o1_0.last_name,o1_0.telephone,p1_0.owner_id,p1_0.id,' +
  'p1_0.birth_date,p1_0.name,t1_0.id,t1_0.name from owners o1_0 left join pets p1_0 on o1_0.id=p1_0.owner_id' +
  ' left join types t1_0 on t1_0.id=p1_0.type_id where o1_0.id=? order by p1_0.name';

const OWNER_CONTROLLER = 'org.springframework.samples.petclinic.owner.OwnerController';
const FIND_FORM = { className: OWNER_CONTROLLER, methodName: 'processFindForm', lineNumber: 112 };
const SHOW_OWNER = { className: OWNER_CONTROLLER, methodName: 'showOwner', lineNumber: 165 };

const param = (index, jdbcType, length, trailingWildcard = false) => ({
  index,
  jdbcType,
  isNull: false,
  length,
  leadingWildcard: false,
  trailingWildcard,
});
const PREFIX = param(1, 'VARCHAR', 'UP_TO_8', true);
const INT_1 = param(1, 'INTEGER', 'NOT_APPLICABLE');
const INT_2 = param(2, 'INTEGER', 'NOT_APPLICABLE');

function event(clock, requestId, endpoint, sql, durationNanos, params, location) {
  return {
    requestId,
    endpoint,
    startedAtEpochMillis: clock.next++,
    durationNanos,
    sql,
    params,
    location,
    batchSize: 1,
    success: true,
  };
}

function batch(statements, sentAt) {
  return {
    protocolVersion: 1,
    appName: 'petclinic',
    collectorVersion: '0.1.0',
    sentAtEpochMillis: sentAt,
    droppedEvents: 0,
    statements,
  };
}

function ownerList(clock, sentAt, requestId, visitsPerOwner) {
  const statements = [event(clock, requestId, 'GET /owners', OWNERS_SQL, 900000, [PREFIX, INT_2], FIND_FORM)];
  for (const visits of visitsPerOwner) {
    statements.push(event(clock, requestId, 'GET /owners', PETS_SQL, 120000, [INT_1], FIND_FORM));
    for (let i = 0; i < visits; i++) {
      statements.push(event(clock, requestId, 'GET /owners', VISITS_SQL, 80000, [INT_1], FIND_FORM));
    }
  }
  statements.push(event(clock, requestId, 'GET /owners', OWNERS_COUNT_SQL, 700000, [PREFIX], FIND_FORM));
  return batch(statements, sentAt);
}

function ownerPage(clock, sentAt, requestId) {
  const endpoint = 'GET /owners/{ownerId}';
  const statements = [event(clock, requestId, endpoint, OWNER_BY_ID_SQL, 300000, [INT_1], SHOW_OWNER)];
  for (let i = 0; i < 6; i++) {
    statements.push(event(clock, requestId, endpoint, VISITS_SQL, 80000, [INT_1], SHOW_OWNER));
  }
  return batch(statements, sentAt);
}

function outsideRequest(clock, sentAt) {
  const statements = [event(clock, null, null, PETS_SQL, 120000, [INT_1], null)];
  for (let i = 0; i < 12; i++) statements.push(event(clock, null, null, VISITS_SQL, 80000, [INT_1], null));
  return batch(statements, sentAt);
}

/** The four batches of the spike as JSON strings, timed a minute before now; request IDs unique per call. */
export function spikeBatches(suffix) {
  const now = Date.now();
  const clock = { next: now - 60000 };
  return [
    ownerList(clock, now, `req-abc-${suffix}`, [3, 3, 3, 3, 2]),
    ownerList(clock, now, `req-page3-${suffix}`, [4, 4, 3, 3, 3]),
    ownerPage(clock, now, `req-owner-${suffix}`),
    outsideRequest(clock, now),
  ].map((b) => JSON.stringify(b));
}

/** Per-endpoint guards for the thresholds of a script. */
export function guards(endpoints, abort) {
  const thresholds = {
    http_req_failed: [{ threshold: `rate<${GUARD_ERROR_RATE}`, abortOnFail: abort, delayAbortEval: '20s' }],
  };
  for (const e of endpoints) {
    thresholds[`http_req_duration{endpoint:${e}}`] = [
      { threshold: `p(95)<${GUARD_P95_MS}`, abortOnFail: abort, delayAbortEval: '20s' },
    ];
    // sub-metrics per endpoint, so that the summary has median, p90, p95, p99, max and the error rate of each
    thresholds[`http_req_failed{endpoint:${e}}`] = [`rate<${GUARD_ERROR_RATE}`];
  }
  return thresholds;
}
