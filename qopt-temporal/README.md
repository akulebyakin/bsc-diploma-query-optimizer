# qopt-temporal

Names the SQL of Temporal activities (ADR 0086). Each attempt of an activity is one run,
`ACTIVITY <workflow type>/<activity type>`; a retry is a new run. Workflow code is not touched.

## Use
Add `io.github.akulebyakin.qopt:qopt-temporal` next to a collector starter, in the same version.

| Worker is created by | What to do |
|---|---|
| Temporal Spring Boot starter | nothing; own `TemporalOptionsCustomizer` beans keep working (ADR 0098) |
| the application | `WorkerFactory.newInstance(client, qoptTemporalInterceptor.addTo(options))` |

`addTo` keeps the interceptors that are already in the options; `setWorkerInterceptors` would replace them.
A worker factory without the interceptor gives a warning at the start.

## Limitations
- The frames of qopt are taken out of an activity's error, so Temporal stores the same error as without qopt (ADR 0104).
  Temporal keeps about 4 KB of a stack trace.
- SQL in workflow code is `OTHER Workflow <type>`.
- The workflow id is never sent: it often holds a business number.
- An activity completed from another thread (`doNotCompleteOnReturn`) is measured until its method returns.
- Tested with the starter 1.22.3 (`-alpha`) and 1.42.0; the SDK of the application is used.
