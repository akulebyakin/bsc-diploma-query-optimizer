/**
 * Batches of the collector shaped like the PetClinic spike (bench/petclinic/README.md), the same statements and
 * counts as qopt-worker's SpikeBatches and PetClinicAnalysisIT: two owner-list requests with 14 and 17 repeated
 * `visits` queries (N+1 above the threshold of 10), an owner page with 6 (below), and statements outside a request.
 * On a copy with 20,000 owners the analysis reports one N+1 problem and two full table scans on `owners` with an
 * index suggestion (text_pattern_ops). Timestamps are recent, so that the requests fall into every workload period.
 */
export const OWNERS_SQL =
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

interface Param {
  index: number;
  jdbcType: string;
  isNull: boolean;
  length: string;
  leadingWildcard: boolean;
  trailingWildcard: boolean;
}
const param = (index: number, jdbcType: string, length: string, trailingWildcard = false): Param => ({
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

type Location = typeof FIND_FORM;

export interface EventBatch {
  protocolVersion: 1;
  appName: string;
  collectorVersion: string;
  sentAtEpochMillis: number;
  droppedEvents: number;
  statements: unknown[];
}

class Clock {
  constructor(private next: number) {}
  tick(): number {
    return this.next++;
  }
}

function event(
  clock: Clock,
  requestId: string | null,
  endpoint: string | null,
  sql: string,
  durationNanos: number,
  params: Param[],
  location: Location | null,
) {
  return {
    requestId,
    endpoint,
    startedAtEpochMillis: clock.tick(),
    durationNanos,
    sql,
    params,
    location,
    batchSize: 1,
    success: true,
  };
}

function batch(statements: unknown[], sentAt: number): EventBatch {
  return {
    protocolVersion: 1,
    appName: 'petclinic',
    collectorVersion: '0.1.0',
    sentAtEpochMillis: sentAt,
    droppedEvents: 0,
    statements,
  };
}

function ownerList(clock: Clock, sentAt: number, requestId: string, visitsPerOwner: number[]): EventBatch {
  const statements = [
    event(clock, requestId, 'GET /owners', OWNERS_SQL, 900_000, [PREFIX, INT_2], FIND_FORM),
  ];
  for (const visits of visitsPerOwner) {
    statements.push(event(clock, requestId, 'GET /owners', PETS_SQL, 120_000, [INT_1], FIND_FORM));
    for (let i = 0; i < visits; i++) {
      statements.push(event(clock, requestId, 'GET /owners', VISITS_SQL, 80_000, [INT_1], FIND_FORM));
    }
  }
  statements.push(event(clock, requestId, 'GET /owners', OWNERS_COUNT_SQL, 700_000, [PREFIX], FIND_FORM));
  return batch(statements, sentAt);
}

function ownerPage(clock: Clock, sentAt: number, requestId: string): EventBatch {
  const endpoint = 'GET /owners/{ownerId}';
  const statements = [event(clock, requestId, endpoint, OWNER_BY_ID_SQL, 300_000, [INT_1], SHOW_OWNER)];
  for (let i = 0; i < 6; i++) {
    statements.push(event(clock, requestId, endpoint, VISITS_SQL, 80_000, [INT_1], SHOW_OWNER));
  }
  return batch(statements, sentAt);
}

function outsideRequest(clock: Clock, sentAt: number): EventBatch {
  const statements = [event(clock, null, null, PETS_SQL, 120_000, [INT_1], null)];
  for (let i = 0; i < 12; i++) statements.push(event(clock, null, null, VISITS_SQL, 80_000, [INT_1], null));
  return batch(statements, sentAt);
}

/** The four batches of the spike, timed a minute before `now`. */
export function spikeBatches(now = Date.now()): EventBatch[] {
  const clock = new Clock(now - 60_000);
  return [
    ownerList(clock, now, 'req-abc', [3, 3, 3, 3, 2]),
    ownerList(clock, now, 'req-page3', [4, 4, 3, 3, 3]),
    ownerPage(clock, now, 'req-owner'),
    outsideRequest(clock, now),
  ];
}
