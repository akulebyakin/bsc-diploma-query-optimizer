#!/usr/bin/env python3
"""Writes the Postman collection and environment of the API test (docs/testing/api/, docs/testing/qa/08-tools.md).

The collection is generated so that its requests, assertions and the batches it sends stay reviewable as code; the
JSON files are the artefacts that Postman and Newman open. Run after editing this file:
    python3 scripts/testing/api/build-collection.py
Run the collection on the compose stack with scripts/testing/api/run-newman.sh.

Expected results come from docs/api/openapi.yaml (status codes, `code` of the Problem body, required fields) and
the ADRs named next to each request. Authentication is the one of scripts/testing/load/lib.js: a client-credentials
token of the Keycloak client `qopt-scripts`, whose platform account has the roles DEVELOPER and DBA (ADR 0037), and
the project key as Bearer token for the ingest endpoint.
"""
from __future__ import annotations

import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
OUT = ROOT / 'docs/testing/api'

# ------------------------------------------------------------------------------------------------- shared scripts
TOKEN_PREREQUEST = r"""
// A client-credentials token of qopt-scripts, renewed after 240 s (the realm issues 300 s tokens), as lib.js does.
const expires = Number(pm.collectionVariables.get('tokenExpires') || 0);
if (!pm.collectionVariables.get('accessToken') || Date.now() > expires) {
  pm.sendRequest({
    url: pm.environment.get('tokenUrl'),
    method: 'POST',
    header: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: { mode: 'urlencoded', urlencoded: [
      { key: 'grant_type', value: 'client_credentials' },
      { key: 'client_id', value: 'qopt-scripts' },
      { key: 'client_secret', value: pm.environment.get('scriptsClientSecret') },
    ] },
  }, (err, res) => {
    if (err || res.code !== 200) { throw new Error('token request failed: ' + (err || res.code)); }
    pm.collectionVariables.set('accessToken', res.json().access_token);
    pm.collectionVariables.set('tokenExpires', String(Date.now() + 240000));
  });
}
"""

COLLECTION_TEST = r"""
// Every response: no stack trace, Java class or SQL error text in the body (ADR 0021: Problem Details only).
pm.test('[all] body leaks no stack trace or exception', () => {
  pm.expect(pm.response.text()).to.not.match(/\bat (io\.github|org\.springframework|java\.)|Exception:|SQLState/);
});
"""

# The PetClinic batches of scripts/testing/load/lib.js (the system test and SpikeBatches shapes), plus a fifth one
# that ends the recording with an empty owner search (LIKE '%', a leading wildcard): the retest of E2E-3, where the
# replay took the parameter shape of the latest execution only and refused the verification.
BATCHES_PREREQUEST = r"""
const OWNERS_SQL = 'select o1_0.id,o1_0.address,o1_0.city,o1_0.first_name,o1_0.last_name,o1_0.telephone from owners o1_0 where o1_0.last_name like ? escape ?';
const PETS_SQL = 'select p1_0.owner_id,p1_0.id,p1_0.birth_date,p1_0.name,t1_0.id,t1_0.name from pets p1_0 left join types t1_0 on t1_0.id=p1_0.type_id where p1_0.owner_id=? order by p1_0.name';
const VISITS_SQL = 'select v1_0.pet_id,v1_0.id,v1_0.visit_date,v1_0.description from visits v1_0 where v1_0.pet_id=? order by v1_0.visit_date';
const OWNERS_COUNT_SQL = 'select count(o1_0.id) from owners o1_0 where o1_0.last_name like ? escape ?';
const OWNER_BY_ID_SQL = 'select o1_0.id,o1_0.address,o1_0.city,o1_0.first_name,o1_0.last_name,o1_0.telephone,p1_0.owner_id,p1_0.id,p1_0.birth_date,p1_0.name,t1_0.id,t1_0.name from owners o1_0 left join pets p1_0 on o1_0.id=p1_0.owner_id left join types t1_0 on t1_0.id=p1_0.type_id where o1_0.id=? order by p1_0.name';
const CTRL = 'org.springframework.samples.petclinic.owner.OwnerController';
const FIND = { className: CTRL, methodName: 'processFindForm', lineNumber: 112 };
const SHOW = { className: CTRL, methodName: 'showOwner', lineNumber: 165 };
const param = (index, jdbcType, length, leading, trailing) =>
  ({ index, jdbcType, isNull: false, length, leadingWildcard: leading, trailingWildcard: trailing });
const PREFIX = param(1, 'VARCHAR', 'UP_TO_8', false, true);
const MATCH_ALL = param(1, 'VARCHAR', 'UP_TO_8', true, true);
const INT_1 = param(1, 'INTEGER', 'NOT_APPLICABLE', false, false);
const INT_2 = param(2, 'INTEGER', 'NOT_APPLICABLE', false, false);
const now = Date.now();
const clock = { next: now - 60000 };
const run = pm.environment.get('runId') || String(now);
const ev = (requestId, endpoint, sql, durationNanos, params, location) => ({
  requestId, endpoint, startedAtEpochMillis: clock.next++, durationNanos, sql, params, location, batchSize: 1, success: true });
const batch = (statements) => ({ protocolVersion: 1, appName: 'petclinic', collectorVersion: '0.1.0',
  sentAtEpochMillis: now, droppedEvents: 0, statements });
const ownerList = (requestId, visitsPerOwner, like) => {
  const s = [ev(requestId, 'GET /owners', OWNERS_SQL, 900000, [like, INT_2], FIND)];
  for (const visits of visitsPerOwner) {
    s.push(ev(requestId, 'GET /owners', PETS_SQL, 120000, [INT_1], FIND));
    for (let i = 0; i < visits; i++) s.push(ev(requestId, 'GET /owners', VISITS_SQL, 80000, [INT_1], FIND));
  }
  s.push(ev(requestId, 'GET /owners', OWNERS_COUNT_SQL, 700000, [like], FIND));
  return batch(s);
};
const ownerPage = (requestId) => {
  const s = [ev(requestId, 'GET /owners/{ownerId}', OWNER_BY_ID_SQL, 300000, [INT_1], SHOW)];
  for (let i = 0; i < 6; i++) s.push(ev(requestId, 'GET /owners/{ownerId}', VISITS_SQL, 80000, [INT_1], SHOW));
  return batch(s);
};
const outside = () => {
  const s = [ev(null, null, PETS_SQL, 120000, [INT_1], null)];
  for (let i = 0; i < 12; i++) s.push(ev(null, null, VISITS_SQL, 80000, [INT_1], null));
  return batch(s);
};
const batches = [ownerList('req-abc-' + run, [3, 3, 3, 3, 2], PREFIX), ownerList('req-page3-' + run, [4, 4, 3, 3, 3], PREFIX),
  ownerPage('req-owner-' + run), outside(), ownerList('req-empty-' + run, [], MATCH_ALL)];
batches.forEach((b, i) => pm.collectionVariables.set('batch' + i, JSON.stringify(b)));
pm.collectionVariables.set('batchStatements', String(batches.reduce((n, b) => n + b.statements.length, 0)));
"""


def poll(var: str, done: str, max_tries: int, tests: list[str]) -> list[str]:
    """Test script of a request that repeats itself until `done` (a JS expression on `body`); the assertions run once,
    on the last answer, so a pass counts each of them once."""
    return [
        f"const tries = Number(pm.collectionVariables.get('{var}') || 0);",
        "const body = pm.response.code === 200 ? pm.response.json() : {};",
        f"if (!({done}) && tries < {max_tries}) {{",
        f"  pm.collectionVariables.set('{var}', String(tries + 1));",
        "  postman.setNextRequest(pm.info.requestName);",
        "} else {",
        f"  pm.collectionVariables.set('{var}', '0');",
        *['  ' + t for t in tests],
        "}",
    ]


def wait(ms: int) -> str:
    return f"setTimeout(() => {{}}, Number(pm.collectionVariables.get('pollWait') || {ms}));"


def problem(status: int, code: str, title: str = '') -> list[str]:
    """Assertions of an error answer: status, Problem Details media type and code (OpenAPI `Problem`)."""
    t = title or f'{status} {code}'
    return [
        f"pm.test('{t}: status {status}', () => pm.response.to.have.status({status}));",
        "pm.test('" + t + ": application/problem+json', () => pm.expect(pm.response.headers.get('Content-Type')).to.include('application/problem+json'));",
        f"pm.test('{t}: code {code}', () => pm.expect(pm.response.json().code).to.eql('{code}'));",
    ]


def field_error(status: int, field: str, code: str) -> list[str]:
    return problem(status, 'VALIDATION_FAILED', f'{field} {code}') + [
        f"pm.test('{field} {code}: field error names {field}', () => pm.expect(pm.response.json().fieldErrors[0].field).to.eql('{field}'));",
        f"pm.test('{field} {code}: field error code {code}', () => pm.expect(pm.response.json().fieldErrors[0].code).to.eql('{code}'));",
    ]


def req(name, method, path, tests, body=None, auth='scripts', headers=None, pre=None, tc=''):
    """One request. auth: 'scripts' (the collection's Bearer token), 'none', 'ingest' (the project key) or a literal."""
    header = [{'key': 'Accept', 'value': 'application/json'}]
    if body is not None:
        header.append({'key': 'Content-Type', 'value': 'application/json'})
    for k, v in (headers or {}).items():
        header = [h for h in header if h['key'] != k] + [{'key': k, 'value': v}]
    item = {'name': name, 'request': {'method': method, 'header': header, 'url': '{{baseUrl}}/api/v1' + path}}
    if tc:
        item['request']['description'] = f'Test cases: {tc}'
    if auth == 'none':
        item['request']['auth'] = {'type': 'noauth'}
    elif auth == 'ingest':
        item['request']['auth'] = {'type': 'bearer', 'bearer': [{'key': 'token', 'value': '{{ingestKey}}', 'type': 'string'}]}
    elif auth != 'scripts':
        item['request']['auth'] = {'type': 'bearer', 'bearer': [{'key': 'token', 'value': auth, 'type': 'string'}]}
    if body is not None:
        item['request']['body'] = {'mode': 'raw', 'raw': body if isinstance(body, str) else json.dumps(body)}
    events = []
    if pre:
        events.append({'listen': 'prerequest', 'script': {'type': 'text/javascript', 'exec': pre.strip().splitlines()}})
    events.append({'listen': 'test', 'script': {'type': 'text/javascript', 'exec': '\n'.join(tests).strip().splitlines()}})
    item['event'] = events
    return item


def token_request():
    item = req('Token: client credentials of qopt-scripts', 'POST', '', [
        "pm.test('token: status 200', () => pm.response.to.have.status(200));",
        "pm.test('token: Bearer type', () => pm.expect(pm.response.json().token_type).to.match(/bearer/i));",
        "pm.test('token: an access token is issued', () => pm.expect(pm.response.json().access_token).to.be.a('string').and.not.empty);",
        "pm.test('token: lifetime 300 s (realm setting)', () => pm.expect(pm.response.json().expires_in).to.eql(300));",
    ], auth='none', tc='TC-AUTH-04')
    item['request']['url'] = '{{tokenUrl}}'
    item['request']['header'] = [{'key': 'Content-Type', 'value': 'application/x-www-form-urlencoded'}]
    item['request']['body'] = {'mode': 'urlencoded', 'urlencoded': [
        {'key': 'grant_type', 'value': 'client_credentials'}, {'key': 'client_id', 'value': 'qopt-scripts'},
        {'key': 'client_secret', 'value': '{{scriptsClientSecret}}'}]}
    return item


def folder(name, description, items):
    return {'name': name, 'description': description, 'item': items}


P = '/projects/{{projectId}}'
OK_JSON = "pm.test('{t}: status {s}', () => pm.response.to.have.status({s}));"


def ok(t, s=200):
    return [OK_JSON.format(t=t, s=s)]


ITEMS = [
    folder('Auth', 'Keycloak token, 401 and 403 (TC-AUTH-04, TC-AUTH-07, TC-DEC-06; ADR 0019, 0037)', [
        token_request(),
        req('Projects without credentials', 'GET', '/projects', problem(401, 'UNAUTHENTICATED'), auth='none', tc='TC-AUTH-04'),
        req('Projects with a token that is not one', 'GET', '/projects', problem(401, 'UNAUTHENTICATED', '401 bad token'),
            auth='not-a-token', tc='TC-AUTH-04'),
        req('Users: script client is forbidden', 'GET', '/users', problem(403, 'FORBIDDEN'), tc='TC-AUTH-07'),
        req('New access key: script client does not own the project', 'POST', P + '/access-key',
            problem(403, 'FORBIDDEN', '403 access key'), tc='TC-AUTH-05'),
    ]),
    folder('Projects', 'Project read operations (listProjects, getProject, getConnection, listEndpoints)', [
        req('List projects', 'GET', '/projects', ok('projects') + [
            "pm.test('projects: the seeded project is listed', () => pm.expect(pm.response.json().map(p => p.id)).to.include(Number(pm.environment.get('projectId'))));",
            "pm.test('projects: required fields of ProjectSummary', () => pm.response.json().forEach(p => pm.expect(p).to.include.keys('id','name','queriesLast24h','openProblems','registeredAt','hasSnapshot','canManage')));",
        ]),
        req('Project', 'GET', P, ok('project') + [
            "pm.test('project: id is the seeded one', () => pm.expect(pm.response.json().id).to.eql(Number(pm.environment.get('projectId'))));",
        ]),
        req('Unknown project', 'GET', '/projects/999999999', problem(404, 'NOT_FOUND', '404 project'), tc='TC-API-03'),
        req('Project id that is not a number', 'GET', '/projects/abc', problem(422, 'VALIDATION_FAILED', '422 path id'),
            tc='TC-API-02'),
    ]),
    folder('Snapshots', 'Database copies: server folder (addSnapshot as DBA; V-16, ERR-14) and upload (ADR 0078)', [
        req('Register the database copy', 'POST', P + '/snapshots', ok('snapshot', 201) + [
            "pm.test('snapshot: file name echoed', () => pm.expect(pm.response.json().fileName).to.eql(pm.environment.get('snapshotFile')));",
            "pm.test('snapshot: PostgreSQL 18 dump', () => pm.expect(String(pm.response.json().serverVersion)).to.match(/^18/));",
            "pm.collectionVariables.set('snapshotId', String(pm.response.json().id));",
        ], body='{"fileName":"{{snapshotFile}}"}', tc='TC-VER-01'),
        req('Same copy again', 'POST', P + '/snapshots', problem(409, 'SNAPSHOT_EXISTS', '409 same copy'),
            body='{"fileName":"{{snapshotFile}}"}'),
        req('A file that is not in the folder', 'POST', P + '/snapshots',
            problem(422, 'SNAPSHOT_NOT_IN_FOLDER', '422 missing file'), body={'fileName': 'no-such-file.dump'}),
        req('Copy with a wrong media type', 'POST', P + '/snapshots',
            problem(415, 'UNSUPPORTED_MEDIA_TYPE', '415 media type'), body='fileName=x',
            headers={'Content-Type': 'text/plain'}, tc='TC-API-02'),
        req('Upload over the limit', 'POST', P + '/snapshot-uploads', problem(422, 'SNAPSHOT_TOO_LARGE', '422 too large'),
            body={'fileName': 'large.dump', 'sizeBytes': 1 << 40, 'lastModified': 0}),
        req('Start an upload', 'POST', P + '/snapshot-uploads', ok('upload') + [
            "pm.test('upload: starts at byte 0', () => pm.expect(pm.response.json().offset).to.eql(0));",
            "pm.collectionVariables.set('uploadId', pm.response.json().id);",
        ], body={'fileName': 'small.dump', 'sizeBytes': 100, 'lastModified': 0}),
        req('Finish an upload without its bytes', 'POST', P + '/snapshot-uploads/{{uploadId}}/complete',
            problem(409, 'SNAPSHOT_UPLOAD_OFFSET', '409 bytes missing')),
        req('Cancel the upload', 'DELETE', P + '/snapshot-uploads/{{uploadId}}',
            ["pm.test('cancel: status 204', () => pm.response.to.have.status(204));"]),
        req('Delete an unknown copy', 'DELETE', P + '/snapshots/999999999', problem(404, 'NOT_FOUND', '404 copy')),
        req('List copies', 'GET', P + '/snapshots', ok('copies') + [
            "pm.test('copies: the registered copy is listed', () => pm.expect(pm.response.json().items.map(s => s.id)).to.include(Number(pm.collectionVariables.get('snapshotId'))));",
        ]),
    ]),
    folder('Ingest', 'Collector endpoint of qopt-ingest (TC-ING-01..03; US7.1)', [
        req('Batch without a key', 'POST', '/ingest/batches', ["pm.test('no key: status 401', () => pm.response.to.have.status(401));"],
            body='{{batch0}}', auth='none', pre=BATCHES_PREREQUEST, tc='TC-ING-02'),
        req('Batch with a wrong key', 'POST', '/ingest/batches', ["pm.test('wrong key: status 401', () => pm.response.to.have.status(401));"],
            body='{{batch0}}', auth='wrong-key-0000000000000000000000000000000000', tc='TC-ING-02'),
        req('Batch that is not JSON', 'POST', '/ingest/batches', ["pm.test('not JSON: status 400', () => pm.response.to.have.status(400));"],
            body='{"protocolVersion": 1,', auth='ingest', tc='TC-ING-03'),
        req('Batch with an unknown field', 'POST', '/ingest/batches', ["pm.test('unknown field: status 400', () => pm.response.to.have.status(400));"],
            body='{"protocolVersion":1,"appName":"petclinic","collectorVersion":"0.1.0","sentAtEpochMillis":1,"droppedEvents":0,"statements":[],"extra":true}',
            auth='ingest', tc='TC-ING-03'),
        *[req(f'Batch {i + 1} of 5', 'POST', '/ingest/batches', [f"pm.test('batch {i + 1}: status 202', () => pm.response.to.have.status(202));"],
              body='{{batch%d}}' % i, auth='ingest', tc='TC-ING-01') for i in range(5)],
    ]),
    folder('Analysis', 'startAnalysis (ADMINISTRATOR or the script client) and the latest run', [
        req('Start an analysis', 'POST', P + '/analyses', ok('analysis', 202) + [
            "pm.test('analysis: project id echoed', () => pm.expect(pm.response.json().projectId).to.eql(Number(pm.environment.get('projectId'))));",
        ]),
        req('Wait for the analysis', 'GET', P + '/analyses/latest',
            poll('analysisTries', "body.problemsDetected >= 3 && body.fullScanStatus === 'DONE'", 90, ok('latest analysis') + [
                "pm.test('latest analysis: at least 3 problems', () => pm.expect(pm.response.json().problemsDetected).to.be.at.least(3));",
                "pm.test('latest analysis: full scan checked on the copy', () => pm.expect(pm.response.json().fullScanStatus).to.eql('DONE'));",
                "pm.test('latest analysis: every batch statement counted', () => pm.expect(pm.response.json().statements).to.be.at.least(Number(pm.collectionVariables.get('batchStatements'))));",
            ]), pre=wait(2000), tc='TC-DET-01, TC-DET-03'),
        req('Connection state', 'GET', P + '/connection', ok('connection') + [
            "pm.test('connection: queries received', () => pm.expect(pm.response.json().queries).to.be.above(0));",
            "pm.test('connection: state LIVE', () => pm.expect(pm.response.json().state).to.eql('LIVE'));",
        ]),
        req('Endpoints', 'GET', P + '/endpoints', ok('endpoints') + [
            "pm.test('endpoints: route patterns, not URLs', () => pm.expect(JSON.stringify(pm.response.json())).to.include('GET /owners/{ownerId}'));",
        ], tc='TC-ING-05'),
    ]),
    folder('Problems', 'listProblems, getProblem, paging (TC-DET-01, TC-DET-05, TC-API-01, TC-API-03)', [
        req('List problems', 'GET', P + '/problems', ok('problems') + [
            "const items = pm.response.json().items;",
            "pm.test('problems: an N+1 and a full scan are found', () => { pm.expect(items.map(p => p.type)).to.include.members(['N_PLUS_ONE', 'FULL_SCAN']); });",
            "pm.test('problems: sorted by share of time, descending', () => { for (let i = 1; i < items.length; i++) pm.expect(items[i - 1].shareOfTime ?? -1).to.be.at.least(items[i].shareOfTime ?? -1); });",
            "pm.test('problems: page object present', () => pm.expect(pm.response.json().page).to.include.keys('number','size','totalElements','totalPages'));",
            "pm.collectionVariables.set('nPlusOneProblem', String(items.find(p => p.type === 'N_PLUS_ONE').id));",
        ], tc='TC-DET-05'),
        req('Problems of one endpoint', 'GET', P + '/problems?endpoint=GET%20%2Fowners%2F%7BownerId%7D', ok('endpoint filter') + [
            "pm.test('endpoint filter: only GET /owners/{ownerId}', () => pm.response.json().items.forEach(p => pm.expect(p.endpoint).to.eql('GET /owners/{ownerId}')));",
        ], tc='TC-DET-05'),
        req('Only full scans', 'GET', P + '/problems?type=FULL_SCAN', ok('full scans') + [
            "pm.test('full scans: only FULL_SCAN', () => pm.response.json().items.forEach(p => pm.expect(p.type).to.eql('FULL_SCAN')));",
            "pm.collectionVariables.set('fullScanIds', JSON.stringify(pm.response.json().items.map(p => p.id)));",
        ]),
        req('N+1 problem written by the worker (E2E-1)', 'GET', '/problems/{{nPlusOneProblem}}', ok('N+1 problem') + [
            "const p = pm.response.json();",
            "pm.test('N+1 problem: repeat count of the visits query at least 10', () => pm.expect(p.nPlusOne.repeatMax || p.calls).to.be.at.least(10));",
            "pm.test('N+1 problem: one N+1 suggestion', () => pm.expect(p.suggestions.map(s => s.kind)).to.include('N_PLUS_ONE_FIX'));",
            "pm.collectionVariables.set('nPlusOneSuggestion', String(p.suggestions.find(s => s.kind === 'N_PLUS_ONE_FIX').id));",
        ], tc='TC-SUG-04, TC-DET-01'),
        req('Unknown problem', 'GET', '/problems/999999999', problem(404, 'NOT_FOUND', '404 problem'), tc='TC-API-03'),
        req('Page size 0', 'GET', P + '/problems?size=0', field_error(422, 'size', 'OUT_OF_RANGE'), tc='TC-API-01'),
        req('Page size 1', 'GET', P + '/problems?size=1', ok('size 1') + [
            "pm.test('size 1: one item', () => pm.expect(pm.response.json().items.length).to.eql(1));",
            "pm.test('size 1: page size echoed', () => pm.expect(pm.response.json().page.size).to.eql(1));",
        ], tc='TC-API-01'),
        req('Page size 200', 'GET', P + '/problems?size=200', ok('size 200') + [
            "pm.test('size 200: page size echoed', () => pm.expect(pm.response.json().page.size).to.eql(200));",
        ], tc='TC-API-01'),
        req('Page size 201', 'GET', P + '/problems?size=201', field_error(422, 'size', 'OUT_OF_RANGE'), tc='TC-API-01'),
        req('Page -1', 'GET', P + '/problems?page=-1', field_error(422, 'page', 'OUT_OF_RANGE'), tc='TC-API-01'),
    ]),
    folder('Suggestions', 'getSuggestion, listSuggestions, decide (TC-SUG-03, TC-SUG-04, TC-DEC-06)', [
        req('N+1 suggestion written by the worker (E2E-1)', 'GET', '/suggestions/{{nPlusOneSuggestion}}', ok('N+1 suggestion') + [
            "const s = pm.response.json();",
            "pm.test('N+1 suggestion: kind N_PLUS_ONE_FIX, status UNVERIFIED', () => { pm.expect(s.kind).to.eql('N_PLUS_ONE_FIX'); pm.expect(s.status).to.eql('UNVERIFIED'); });",
            "pm.test('N+1 suggestion: the change is code, not prose', () => pm.expect(s.change).to.match(/@BatchSize|batch_fetch_size|join fetch/i));",
        ], tc='TC-SUG-04'),
        req('Verification options of the N+1 suggestion (E2E-1)', 'GET', '/suggestions/{{nPlusOneSuggestion}}/verification-options', ok('N+1 options') + [
            "pm.test('N+1 options: run limits 10 to 50', () => { pm.expect(pm.response.json().minRepetitions).to.eql(10); pm.expect(pm.response.json().maxRepetitions).to.eql(50); });",
        ], tc='TC-SUG-04, TC-VER-02'),
        req('Index suggestions: one per index (E2E-6)', 'GET', P + '/suggestions?kind=CREATE_INDEX', ok('index suggestions') + [
            "const items = pm.response.json().items;",
            "pm.test('index suggestions: no two with the same title', () => pm.expect(new Set(items.map(s => s.title)).size).to.eql(items.length));",
            "const scans = JSON.parse(pm.collectionVariables.get('fullScanIds'));",
            "pm.test('index suggestions: fewer than the full-scan problems they address', () => pm.expect(items.length).to.be.below(scans.length + 1));",
            "pm.test('index suggestions: a suggestion lists every problem it addresses', () => items.forEach(s => pm.expect(s.problemIds).to.include(s.problemId)));",
        ], tc='TC-SUG-03'),
        req('Wrong status filter', 'GET', P + '/suggestions?status=OPENED', field_error(422, 'status', 'FORMAT'), tc='TC-API-02'),
        req('Decide as script client', 'POST', '/suggestions/{{nPlusOneSuggestion}}/decision',
            problem(403, 'FORBIDDEN', '403 decide'), body={'decision': 'ACCEPT', 'expectedStatus': 'UNVERIFIED'}, tc='TC-DEC-06'),
    ]),
    folder('Verification', 'startVerification, getVerification, getVerificationResult, cancelVerification (TC-VER-01..06, retest E2E-3)', [
        req('Count-query problem and its suggestion', 'GET', '/problems/{{countProblem}}', poll(
            'countIndex', "(body.query || '').startsWith('select count(')",
            20, ok('count problem') + [
                "const p = pm.response.json();",
                "pm.test('count problem: the owner count statement', () => pm.expect(p.query).to.match(/^select count\\(/));",
                "pm.test('count problem: an index suggestion', () => pm.expect(p.suggestions.map(s => s.kind)).to.include('CREATE_INDEX'));",
                "pm.collectionVariables.set('indexSuggestion', String(p.suggestions.find(s => s.kind === 'CREATE_INDEX').id));",
            ]), pre="""
// walks the full-scan problems until the owner count statement, as run.sh picks it
const ids = JSON.parse(pm.collectionVariables.get('fullScanIds'));
pm.collectionVariables.set('countProblem', String(ids[Math.min(Number(pm.collectionVariables.get('countIndex') || 0), ids.length - 1)]));
""", tc='TC-VER-01'),
        req('Verification options', 'GET', '/suggestions/{{indexSuggestion}}/verification-options', ok('options') + [
            "const o = pm.response.json();",
            "pm.test('options: default 10 runs, limits 10 to 50', () => { pm.expect(o.defaultRepetitions).to.eql(10); pm.expect([o.minRepetitions, o.maxRepetitions]).to.eql([10, 50]); });",
            "pm.test('options: a workload with recorded requests', () => pm.expect(o.workloads.some(w => w.requests > 0)).to.be.true);",
            "pm.collectionVariables.set('workloadId', o.workloads.find(w => w.requests > 0).id);",
        ], tc='TC-VER-02'),
        req('Runs 9', 'POST', '/suggestions/{{indexSuggestion}}/verifications', field_error(422, 'repetitions', 'OUT_OF_RANGE'),
            body='{"snapshotId": {{snapshotId}}, "workloadId": "{{workloadId}}", "repetitions": 9}', tc='TC-VER-02'),
        req('Runs 51', 'POST', '/suggestions/{{indexSuggestion}}/verifications', field_error(422, 'repetitions', 'OUT_OF_RANGE'),
            body='{"snapshotId": {{snapshotId}}, "workloadId": "{{workloadId}}", "repetitions": 51}', tc='TC-VER-02'),
        req('Workload id of another period', 'POST', '/suggestions/{{indexSuggestion}}/verifications', field_error(422, 'workloadId', 'FORMAT'),
            body='{"snapshotId": {{snapshotId}}, "workloadId": "GET /owners|1y", "repetitions": 10}', tc='TC-VER-02'),
        req('Start a verification with 10 runs', 'POST', '/suggestions/{{indexSuggestion}}/verifications', ok('start', 201) + [
            "pm.test('start: status QUEUED', () => pm.expect(pm.response.json().status).to.eql('QUEUED'));",
            "pm.test('start: 10 runs', () => pm.expect(pm.response.json().repetitions).to.eql(10));",
            "pm.collectionVariables.set('verificationId', String(pm.response.json().id));",
        ], body='{"snapshotId": {{snapshotId}}, "workloadId": "{{workloadId}}", "repetitions": 10}', tc='TC-VER-01, TC-VER-02'),
        req('Second start while one is active', 'POST', '/suggestions/{{indexSuggestion}}/verifications',
            problem(409, 'VERIFICATION_RUNNING', '409 running') + [
                "pm.test('409 running: names the running verification', () => pm.expect(pm.response.json().runningVerificationId).to.eql(Number(pm.collectionVariables.get('verificationId'))));",
            ], body='{"snapshotId": {{snapshotId}}, "workloadId": "{{workloadId}}", "repetitions": 10}', tc='TC-VER-05'),
        req('Wait for the verification', 'GET', '/verifications/{{verificationId}}',
            poll('verificationTries', "['DONE','FAILED','REFUSED','CANCELLED'].includes(body.status)", 150, ok('verification') + [
                "pm.test('verification: finished, not refused (E2E-3 retest)', () => pm.expect(pm.response.json().status).to.eql('DONE'));",
                "pm.test('verification: has a verdict', () => pm.expect(['IMPROVES','NEUTRAL','DEGRADES','INCONCLUSIVE']).to.include(pm.response.json().verdict));",
            ]), pre=wait(3000), tc='TC-VER-01, TC-VER-08'),
        req('Verification result', 'GET', '/verifications/{{verificationId}}/result', ok('result') + [
            "const r = pm.response.json();",
            "pm.test('result: interval contains the ratio', () => { pm.expect(r.ciLower).to.be.at.most(r.ratio); pm.expect(r.ratio).to.be.at.most(r.ciUpper); });",
            "pm.test('result: neutral zone [0.95, 1.05] and CV limit 0.10 (ADR 0006)', () => { pm.expect([r.neutralLower, r.neutralUpper, r.cvLimit]).to.eql([0.95, 1.05, 0.1]); });",
            "pm.test('result: 10 measured runs per variant', () => { pm.expect(r.measurements.filter(m => m.variant === 'BEFORE').length).to.eql(10); pm.expect(r.measurements.filter(m => m.variant === 'AFTER').length).to.eql(10); });",
            "pm.test('result: median and p95 of both variants', () => [r.before, r.after].forEach(v => pm.expect(v).to.include.keys('medianMs','p95Ms')));",
            "pm.test('result: verdict follows the ADR 0006 rule', () => { const v = r.baselineCv > r.cvLimit ? 'INCONCLUSIVE' : r.ciUpper < 1 ? 'IMPROVES' : r.ciLower > 1 ? 'DEGRADES' : (r.ciLower >= r.neutralLower && r.ciUpper <= r.neutralUpper) ? 'NEUTRAL' : 'INCONCLUSIVE'; pm.expect(r.verdict).to.eql(v); });",
            "pm.test('result: plans before and after recorded', () => pm.expect(r.plans.length).to.be.above(0));",
        ], tc='TC-VER-01, TC-VER-09, TC-VER-11'),
        req('Verifications of the project', 'GET', P + '/verifications', ok('verifications') + [
            "pm.test('verifications: the new one is first (newest first)', () => pm.expect(pm.response.json().items[0].id).to.eql(Number(pm.collectionVariables.get('verificationId'))));",
        ]),
        req('Cancel a finished verification', 'PATCH', '/verifications/{{verificationId}}',
            problem(409, 'VERIFICATION_NOT_CANCELLABLE', '409 not cancellable'), body={'status': 'CANCELLED'}, tc='TC-VER-06'),
        req('Unknown verification', 'GET', '/verifications/999999999', problem(404, 'NOT_FOUND', '404 verification'), tc='TC-API-03'),
    ]),
    folder('Errors', 'Generic error answers (TC-API-02; ADR 0021)', [
        req('Method not allowed', 'DELETE', '/projects', problem(405, 'METHOD_NOT_ALLOWED', '405'), tc='TC-API-02'),
        req('Not acceptable', 'GET', '/projects', problem(406, 'NOT_ACCEPTABLE', '406')[:1] + [
            "pm.test('406: no project list in the body', () => pm.expect(pm.response.text()).to.not.include('queriesLast24h'));",
        ], headers={'Accept': 'text/csv'}, tc='TC-API-02'),
        req('Malformed JSON body', 'POST', '/suggestions/{{indexSuggestion}}/verifications',
            problem(400, 'MALFORMED_REQUEST', '400 malformed'), body='{"snapshotId": ', tc='TC-API-02'),
    ]),
]


def collection() -> dict:
    variables = ['accessToken', 'tokenExpires', 'snapshotId', 'nPlusOneProblem', 'nPlusOneSuggestion', 'fullScanIds',
                 'countProblem', 'countIndex', 'indexSuggestion', 'workloadId', 'verificationId', 'analysisTries',
                 'verificationTries', 'batchStatements', 'pollWait'] + [f'batch{i}' for i in range(5)]
    return {
        'info': {
            'name': 'qopt-api (testing criterion)',
            'description': 'API test of qopt-api and qopt-ingest on the Docker Compose stack. Generated by '
                           'scripts/testing/api/build-collection.py; run with scripts/testing/api/run-newman.sh. '
                           'Expected results from docs/api/openapi.yaml and the ADRs named per folder.',
            'schema': 'https://schema.getpostman.com/json/collection/v2.1.0/collection.json',
        },
        'auth': {'type': 'bearer', 'bearer': [{'key': 'token', 'value': '{{accessToken}}', 'type': 'string'}]},
        'event': [
            {'listen': 'prerequest', 'script': {'type': 'text/javascript', 'exec': TOKEN_PREREQUEST.strip().splitlines()}},
            {'listen': 'test', 'script': {'type': 'text/javascript', 'exec': COLLECTION_TEST.strip().splitlines()}},
        ],
        'variable': [{'key': v, 'value': ''} for v in variables],
        'item': ITEMS,
    }


def environment() -> dict:
    """Values for the compose stack; secrets stay empty here and are passed by run-newman.sh with --env-var."""
    values = {'baseUrl': 'http://localhost:48088', 'tokenUrl': 'http://localhost:48089/realms/qopt/protocol/openid-connect/token',
              'scriptsClientSecret': '', 'ingestKey': '', 'projectId': '', 'snapshotFile': 'petclinic-20000-owners.dump',
              'runId': ''}
    return {'name': 'qopt compose stack (local)', 'values': [
        {'key': k, 'value': v, 'type': 'secret' if k in ('scriptsClientSecret', 'ingestKey') else 'default', 'enabled': True}
        for k, v in values.items()]}


def count(items) -> tuple[int, int]:
    requests = assertions = 0
    for item in items:
        if 'item' in item:
            r, a = count(item['item'])
            requests, assertions = requests + r, assertions + a
            continue
        requests += 1
        for e in item.get('event', []):
            if e['listen'] == 'test':
                assertions += sum(line.count("pm.test(") for line in e['script']['exec'])
    return requests, assertions + requests  # + the collection-level test that runs after every request


if __name__ == '__main__':
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / 'qopt-api.postman_collection.json').write_text(json.dumps(collection(), indent=2) + '\n', encoding='utf-8')
    (OUT / 'qopt-compose.postman_environment.json').write_text(json.dumps(environment(), indent=2) + '\n', encoding='utf-8')
    r, a = count(ITEMS)
    print(f'{r} requests, {a} assertions per pass (polling requests may repeat)')
