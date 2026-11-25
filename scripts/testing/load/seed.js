// Step B17: sends the four PetClinic batches of lib.js once to the project of INGEST_KEY (seed of the read project).
// Fails unless every batch is accepted with 202. Started by run.sh.
import http from 'k6/http';
import { fail } from 'k6';
import { BASE, spikeBatches } from './lib.js';

export const options = { vus: 1, iterations: 1 };

export default function () {
  for (const body of spikeBatches('seed')) {
    const res = http.post(`${BASE}/api/v1/ingest/batches`, body, {
      headers: { Authorization: `Bearer ${__ENV.INGEST_KEY}`, 'Content-Type': 'application/json' },
    });
    if (res.status !== 202) fail(`seed batch: ${res.status} ${res.body}`);
  }
}
