# ADR 0095: Each starter is one library

- Status: accepted; amends ADR 0008 (dependencies of the starters)
- Date: 2026-12-27

## Context
The starter brought four libraries into the application: itself, `qopt-collector-core`, `qopt-protocol`, datasource-proxy.
Spring Boot searches every library of its jar for a file that does not exist. PetClinic does so on every page (45% of its
CPU), so each library costs something even when nothing is collected
([measurement](../experiments/collector-overhead/README.md), goals p95 +5%, CPU +3%).

| Libraries added | One lookup, median of 8 | Fastest |
|---|---|---|
| 0 | 65.0 µs | 63.5 µs |
| 1 | 65.3 µs | 63.7 µs |
| 2 | 66.4 µs | 65.5 µs |
| 4 | 67.1 µs | 66.6 µs |

## Options
| Criterion | Four libraries | Core with protocol and datasource-proxy (two) | Starter with everything (one) |
|---|---|---|---|
| Cost per lookup (fastest) | +5.0% | +3.3% | +0.3% |
| Change for the application | - | none | none |
| Application with its own datasource-proxy | one version for both | separate | separate |
| Collector core named in the application's build | works | works | works, classes twice in the jar |

## Decision
One library. `maven-shade-plugin` puts the core, the protocol and datasource-proxy into both starters. datasource-proxy
moves to the package `io.github.akulebyakin.qopt.shaded.dsproxy`; its licence (MIT) is in the jar.
`qopt-temporal` expects the core from the starter (scope `provided`).

Checked with PetClinic: the starter alone, with datasource-proxy 1.10 of the application, and with
`qopt-collector-core` named as well. About 55,900 statements each, at the same places in the code.

## Consequences
- The dependency of the application stays the same line.
- Starter and `qopt-temporal` must have the same version, as before.
- Code that used datasource-proxy only because the starter brought it has to name it itself; the wrapped `DataSource` is
  no longer a `net.ttddyy.dsproxy.support.ProxyDataSource`.
- Vulnerability scanners that look at jars find datasource-proxy by its `META-INF/maven` entry only.
