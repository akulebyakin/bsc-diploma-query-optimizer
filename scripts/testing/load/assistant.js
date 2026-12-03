// Query tuning assistant (ADR 0046, docs/ai-assistant/08-benchmarks.md): 10 virtual users each start a conversation
// pinned to a problem and ask the prepared question for its type, then one typed follow-up, against a running qopt-api
// with the assistant on and a real model key. Every message is a paid model call: run it only on purpose.
//
//   k6 run -e BASE_URL=https://qopt.example.org -e TOKEN_URL=https://.../realms/qopt/protocol/openid-connect/token \
//          -e SCRIPTS_CLIENT_SECRET=... -e PROJECT_ID=1 -e PROBLEM_ID=12 -e PROBLEM_TYPE=FULL_SCAN \
//          --summary-export docs/ai-assistant/evidence/k6-assistant-summary.json scripts/testing/load/assistant.js
//
// All the virtual users authenticate with one qopt-scripts token, i.e. as ONE platform account. The per-user limit
// (QOPT_ASSISTANT_REQUESTS_PER_MINUTE, default 10) would then refuse most messages: raise it for the run, or count
// 429 as expected (the check below reports them separately). The per-user limit with separate accounts is covered by
// AssistantApiIT (10 users at once).
import http from 'k6/http';
import { check } from 'k6';
import { Counter, Trend } from 'k6/metrics';
import { BASE, bearer, fetchToken, TREND_STATS } from './lib.js';

const PROJECT = __ENV.PROJECT_ID;
const PROBLEM = Number(__ENV.PROBLEM_ID);
const TEMPLATE = __ENV.PROBLEM_TYPE === 'N_PLUS_ONE' ? 'EXPLAIN_N_PLUS_ONE' : 'EXPLAIN_FULL_SCAN';
const FOLLOW_UP = __ENV.FOLLOW_UP || 'Which index would help most, and was it verified?';

const answerTime = new Trend('assistant_answer_ms', true);
const outcomes = new Counter('assistant_outcomes');

export const options = {
  scenarios: {
    users: { executor: 'per-vu-iterations', vus: Number(__ENV.VUS || 10), iterations: 1, maxDuration: '5m' },
  },
  thresholds: {
    // proposal from the task: p95 of an answer below 10 s
    assistant_answer_ms: ['p(95)<10000'],
  },
  summaryTrendStats: TREND_STATS,
};

export function setup() {
  return { token: fetchToken() };
}

function send(headers, conversation, body) {
  const res = http.post(`${BASE}/api/v1/assistant/conversations/${conversation}/messages`, JSON.stringify(body), {
    headers,
    tags: { endpoint: 'sendMessage' },
    timeout: '60s',
  });
  outcomes.add(1, { status: String(res.status) });
  if (res.status === 200) answerTime.add(res.timings.duration);
  check(res, { 'sendMessage: 200': (r) => r.status === 200 });
  return res;
}

export default function (data) {
  const headers = { Authorization: bearer(data.token), 'Content-Type': 'application/json', Accept: 'application/json' };
  const created = http.post(
    `${BASE}/api/v1/projects/${PROJECT}/assistant/conversations`,
    JSON.stringify({ problemId: PROBLEM }),
    { headers, tags: { endpoint: 'createConversation' } },
  );
  if (!check(created, { 'createConversation: 201': (r) => r.status === 201 })) return;
  const id = created.json('id');
  send(headers, id, { template: TEMPLATE, language: 'EN' });
  send(headers, id, { text: FOLLOW_UP });
}
