# qopt-protocol

Contract between the collector (`qopt-collector-core`, used by both starters) and the platform ingest API. Java records without dependencies; JSON field names are the record component names.

## Transport
- `POST {qopt.collector-url}/api/v1/ingest/batches`, body `application/json`, one `EventBatch` per request.
- `POST {qopt.collector-url}/api/v1/ingest/mappings`, one `MappingReport` once after start (ADR 0064): entity, table, attribute and sequence names, fetch, batch sizes, `openInView` and only the keys of `MappingReport.SETTINGS`; any other key is rejected (`400`).
- `POST {url}/api/v1/ingest/version-tests`, one `VersionTestReport` per scenario that `qopt-compare` ran with two versions (ADR 0093): versions, times, names of the fields that differ and changed statements without values.
- Header `Authorization: Bearer <project token>` (US7.1).
- Responses: `202` accepted; `400` malformed, unknown field or unknown `protocolVersion`, or over a platform limit; `401` missing or invalid token (nothing stored); `415` content type other than `application/json`.
- The collector never retries in a way that blocks the application; a failed batch is dropped and counted (NFR6).
- `droppedEvents`: events dropped since the previous batch: queue overflow or failed send; requests not sampled are not counted.
- `requests` and `source` are optional (ADR 0076): finished requests with their times, and `APPLICATION` or `TESTS`. An ingest service older than them answers `400`.
- `appVersion` is optional (ADR 0090): the version of the application, at most 100 characters. An ingest service older than it answers `400`.
- `rowsRead` is optional (ADR 0086): result rows the application read; absent when the result was still open at sending or is not counted.
- `rowsRepeated` and `connection` are optional (ADR 0087). `rowsRepeated`: how many of `rowsRead` the previous run of the same job or activity read as well; the rows are compared inside the application. `connection`: the use of a connection with the most time without SQL, for uses of 0.1 s or more.
- `transaction` is optional (ADR 0105): number of the transaction within the request; absent with auto-commit. In a mapping report an association has optionally `mappedBy`, `declaredFetch` and `keyColumn`.
- `outcome` of a request and `queues` of a batch are optional (ADR 0113), sent with `qopt.run-outcomes`, for listeners and `queues` only with `qopt.listener-outcomes=true`. `outcome`: `failed`, and where known `httpStatus`, `attempt` and `waitedNanos` of a Temporal activity. `queues`: unread `messages` per Kafka `group` and `topic`. An ingest service older than them answers `400`.

## Privacy (US1.4, NFR4)
`sql` has inline literals replaced by `?`. Bind values are never sent; each parameter is described only by `ParamShape`. Adding a field that carries a value requires a new ADR.

## Example
```json
{
  "protocolVersion": 1,
  "appName": "petclinic",
  "collectorVersion": "0.1.0",
  "sentAtEpochMillis": 1793568000000,
  "droppedEvents": 0,
  "statements": [
    {
      "requestId": "6f1c2a",
      "endpoint": "GET /owners",
      "startedAtEpochMillis": 1793567999120,
      "durationNanos": 412000,
      "sql": "select v1_0.pet_id,v1_0.id,v1_0.visit_date,v1_0.description from visits v1_0 where v1_0.pet_id=?",
      "params": [
        { "index": 1, "jdbcType": "INTEGER", "isNull": false, "length": "NOT_APPLICABLE",
          "leadingWildcard": false, "trailingWildcard": false }
      ],
      "location": { "className": "org.springframework.samples.petclinic.owner.OwnerController",
                    "methodName": "processFindForm", "lineNumber": 112 },
      "batchSize": 1,
      "success": true,
      "rowsRead": 2
    }
  ],
  "source": "APPLICATION",
  "requests": [
    { "requestId": "6f1c2a", "endpoint": "GET /owners", "startedAtEpochMillis": 1793567999100,
      "durationNanos": 1741200000, "databaseNanos": 35600000, "statements": 21,
      "connection": { "heldNanos": 1700000000, "databaseNanos": 35600000, "idleNanos": 1500000000,
                      "idleSinceEpochMillis": 1793567999160 } }
  ]
}
```
