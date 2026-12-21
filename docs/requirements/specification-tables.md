# Specification tables

Tables of the business analysis that the thesis document cites by link.

## Identified problems and links to the requirements

| ID | Problem | Found in | Epic | KPI |
|---|---|---|---|---|
| PR1 | Slow statements cannot be traced quickly to the responsible Java code. | 1.1 (P1) | E1, E5, E6 | KPI4 |
| PR2 | N+1 and similar ORM patterns are invisible in review and on small data and appear under load. | 1.1 (P2), 1.2 | E1, E2 | KPI1 |
| PR3 | Recommendations from planner estimates, static rules or LLMs are not checked against real execution and can be harmful. | 1.1 (P3, P4), 1.3 | E3, E4 | KPI2, KPI3 |
| PR4 | The effect of a change, including side effects on writes, is measured ad hoc without repeated runs. | 1.1 (P5, P6) | E4, E5 | KPI2, KPI3 |

## Stakeholders

| Role | Interest in the project | Interest | Influence | System user (actor) |
|---|---|---|---|---|
| Backend developer | Finds and fixes slow queries quickly; needs trustworthy evidence | H | M | Developer |
| Tech lead | Quality, regression risk, team time; approves changes | H | H | Tech Lead |
| Database Administrator (DBA) | Index health, write overhead; can veto an index | H | H | DBA |
| DevOps engineer | Performance impact on the application, deployment, availability | M | M | DevOps Engineer |
| Engineering manager | Response time, infrastructure cost, delivery speed | M | H | No |
| Security or data protection officer | No personal data leaks through SQL parameters | M | H | No |

## Assumptions and constraints

| ID | Type | Description | Impact if it fails |
|---|---|---|---|
| A1 | Constraint | Implementation and experiments are done by one developer on a schedule agreed with the supervisor and must be finished before the final thesis deadline. | Scope is cut in the MoSCoW order of 2.5 |
| A2 | Assumption | A representative workload can be captured in a test or staging environment and replayed. | Scripted load is used; lower external validity (R2) |
| A3 | Assumption | A copy of the database with anonymized or synthetic data of realistic size and distribution is available. | Smaller data; verdicts carry a warning |
| A4 | Constraint | Own local hardware, no paid cloud services in the first version. | Smaller experiment; fewer applications or smaller data |
| A5 | Assumption | At least three open-source Spring and Hibernate applications with a permissive license can be modified | Fewer subjects; weaker generalization (R5) |

## Solution alternatives

| Criterion | A. Collection in the application plus verification | B. Database side only plus replay verification |
|---|---|---|
| Code link, request context, N+1 (PR1, PR2) | Full: collection in the application sees the code location and the request | Poor: statements are normalized, no code context |
| ORM recommendations | Possible: code location is known | Not possible without code location |
| Risk for the target system | Overhead and failure risk in the process; mitigated by NFR1 and NFR6 | Low |
| Effort | Higher: support for several application versions | Lower |
| Decision | Alternative A. PR1 and PR2 need the code location and request context, which the database side lacks. The higher effort and the process risk are accepted and handled by the scope limit, NFR1, NFR6 and risk R4. |  |

## Epics

| ID | Epic | Problems, goals, KPIs | Stories (priority) |
|---|---|---|---|
| E1 | Connect and collect | PR1, PR2; BG1; KPI1, KPI4 | US1.1 M, US1.2 M, US1.3 S, US1.4 M |
| E2 | Detect inefficient queries | PR2; BG2; KPI1 | US2.1 M, US2.2 M, US2.3 S, US2.4 S |
| E3 | Recommend optimizations | PR3; BG3; KPI2, KPI3 | US3.1 M, US3.2 M, US3.3 S, US3.4 S |
| E4 | Verify by replay | PR3, PR4; BG3, BG4; KPI2, KPI3 | US4.1 M, US4.2 M, US4.3 S, US4.4 C |
| E5 | Explore and report | PR1, PR4; BG1, BG4; KPI2, KPI3, KPI4 | US5.1 M, US5.2 M, US5.3 S, US5.4 C, US5.5 W |
| E6 | Live metrics | PR1; BG1; KPI4 | US6.1 S |
| E7 | Administration | Supporting (NFR4, NFR5) | US7.1 M, US7.2 S |

## Personal data and legal basis

| Data category | Purpose | Legal basis | Retention | Access |
|---|---|---|---|---|
| User accounts (name, e-mail, role, password hash) | Authentication | Legitimate interest of the organization, Art. 6(1)(f) | While the account is active | Administrators |
| Database copy for verification | Verification | None needed: anonymized or synthetic data are not personal data (GDPR Recital 26) | Until the project is closed | The Platform (verification) |
| Conversation participants (job role and experience only) | Requirements elicitation | Consent, Art. 6(1)(a) | Notes until the defense | Student, supervisor |

