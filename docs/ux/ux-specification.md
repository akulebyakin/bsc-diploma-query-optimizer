# UX Design Specification

**Web Platform for Automated Detection and Empirically Verified Optimization of Inefficient Database Queries in Java Applications**

Author: Andrei Kulebiakin. Stage 3 (Build and Get Assessed), UX part. Language: English.

Users, navigation, key screens, errors and visual style. Screens are drawn in Figma from this document (section 8).
IDs link the parts: **scenario step (SC1.3) → navigation node (SCR-03) → screen (SCR-03) → message (V-04)**. Screen
values are examples from Spring PetClinic (`bench/petclinic/README.md`), not measurements; usability results come
only from real sessions (section 9).

## Contents
1. [Product context](#1-product-context)
2. [User research and personas](#2-user-research-and-personas)
3. [Navigation scheme (information architecture)](#3-navigation-scheme-information-architecture)
4. [Key scenarios](#4-key-scenarios)
5. [Screens](#5-screens)
6. [Visual style and component library](#6-visual-style-and-component-library)
7. [Exception handling: loading, empty, errors](#7-exception-handling-loading-empty-errors)
8. [Figma file and interactive prototype](#8-figma-file-and-interactive-prototype)
9. [Usability testing](#9-usability-testing)
10. [Decision log](#10-decision-log)
11. [Traceability](#11-traceability)
12. [Accessibility checklist (WCAG 2.2 AA)](#12-accessibility-checklist-wcag-22-aa)

**Where each assessment criterion is answered**

| Criterion | Section |
|---|---|
| 2-3 key scenarios with alternative flows, errors and successful ending | 4 (diagrams `diagrams/sc1..sc3`) |
| Visual style: palette, typography, grid, components and states | 6 |
| At least 3 key screens with error messages and validation | 5.3-5.9, message catalogue 5.10 |
| User research and personas | 2 |
| Usability testing (plan, metrics, results template) | 9 |
| Navigation scheme with sections, transitions, roles and states | 3 |
| Interactive prototype | 8 |
| Accessibility; empty states, network errors, loading | 12, 7 |
| Short justification of every UX decision | "Why" lines in each section, decision log 10 |

## 1. Product context

The platform finds inefficient SQL in Spring Boot and Hibernate applications (N+1, full table scans), proposes a fix
(index or ORM change) and **tests each fix on a separate copy of the database** before anyone trusts it (ADR 0001,
0005, 0006). UI: React SPA over a JSON API (ADR 0011), desktop first, adaptive down to phone and watch (ADR 0014).

| Scope rule | Effect on the interface |
|---|---|
| Verification covers read queries (`SELECT`) | data-changing suggestions are shown but cannot be tested on a copy; they are checked live (SCR-06) |
| The platform never touches the production database (ADR 0003, 0092) | said where users could worry (SCR-07, SCR-08) |
| AI assistant (US3.4) is optional, off by default | off: nothing shown; on: its text is labelled "Generated, not tested" |
| Query values are hidden in the application (US1.4) | shown as `?`, explained when the first data arrive (SCR-04) |

**Words used in the interface** (plain words; every abbreviation explained once):

| Interface word | Meaning | Code in the database (`docs/database`) |
|---|---|---|
| Project | One connected application | `project` |
| Access key | Secret the application uses to send queries | `project.token_sha256` (only its hash is stored) |
| Problem | A detected inefficiency: "Repeated queries (N+1)" or "Full table scan" | `problem`, `N_PLUS_ONE`, `FULL_SCAN` |
| Suggestion | A proposed fix: "Add index", "Fix repeated queries", "Rewrite query" | `recommendation`, `CREATE_INDEX`, `N_PLUS_ONE_FIX`, `QUERY_REWRITE` |
| Database copy | A registered `pg_dump` file restored into a fresh container for testing | `database_snapshot` |
| Verification | Testing a suggestion on a database copy: runs before and after the change | `verification_run` |
| Verdict | Result of a verification: Improves, No meaningful effect, Makes it worse, Inconclusive | `IMPROVES`, `NEUTRAL`, `DEGRADES`, `INCONCLUSIVE` |
| Suggestion status | Not tested, Tested, Accepted, Rejected | `UNVERIFIED`, `VERIFIED`, `ACCEPTED`, `REJECTED` |
| Run | One replay of the recorded workload | `verification_measurement` |

Why "Tested" and not "Verified": `VERIFIED` only means "a verification finished"; "Verified" next to "Makes it worse"
would read as approval (KPI3). So: "Tested" plus the verdict chip (D4).

## 2. User research and personas

### 2.1 Research goals and questions
**Goal:** understand how backend teams find and fix slow database queries today, what they lack, and what they
need to trust a suggested fix, so that the screens support these steps in the right order.

| ID | Research question | Used for |
|---|---|---|
| RQ-U1 | How do developers get from a slow endpoint to the code that runs the slow query, and how long does it take? | SCR-05, SCR-06 (place in code first) |
| RQ-U2 | Which inefficiencies do they meet, and why are they missed before production? | Problem types and their explanation (SCR-06) |
| RQ-U3 | Do they trust suggestions from tools, and what would make them trust one? | Verification and result screens (SCR-07 to SCR-09) |
| RQ-U4 | Who decides whether a change is applied, and on what evidence? | Scenario SC3, decision panel |
| RQ-U5 | Which constraints (privacy, safety of production) must the tool respect? | Hidden values, "production database is not touched" |

### 2.2 Methods, sample and context
The research reuses the elicitation of the BA block (Introduction, Methods; Section 1.1). No new data were
collected for this document.

| Method | Sample and context | What was recorded | Limitations |
|---|---|---|---|
| Informal conversations | 5 developers: backend developers, a tech lead and a principal software engineer, 5 to 20 years of experience; June-October 2026, in person and by video call | Role and experience only (no names, no recordings); notes on real cases | Small, convenience sample from the author's network; no fixed interview guide |
| Online survey (Jotform, 8 questions) | Java developers; open; **n = 2** at the time of writing | Answers only; no names or e-mail addresses | Too small for any quantitative claim; reported qualitatively |
| Published studies | Practitioner surveys and interviews [22] (19 database practitioners), [23] (industrial report), [24] (26 practitioners); studies of real ORM issues [3], [25] | - | Other organizations and partly other stacks |
| Benchmarking of analogs | 5 tools on 6 criteria (BA Section 1.3, Appendix B.6) | Screenshots of the interfaces | Trials on a test application only |

Reference numbers follow the BA document.

**Why these methods:** conversations explain how the work is done and why; the survey checks the same questions
in a fixed form; published studies give a wider base than one person's network; analogs show which interface
patterns users already know. Each one alone is weak; together they point the same way (section 2.3).

### 2.3 Analysis: insights, needs and problems
Findings were grouped by research question (affinity grouping of notes); each insight has at least two sources.

| ID | Insight | Sources | User need | Design response |
|---|---|---|---|---|
| IN1 | Finding the class and method behind a slow query is manual and slow: 15-60 minutes for one survey respondent, more than 4 hours for the other; in one conversation a monthly slowdown took hours to trace in a large code base. | Survey; conversation example 3; [3] | See the place in code next to the query | "Place in code" column in SCR-05 and call path in SCR-06 (D7) |
| IN2 | Repeated queries and missing indexes look cheap on small data and appear only under load or in production. | Conversations 1 and 2; [3], [23] | See why something is a problem, not only that it is | Problem details show repeat count, share of time and a strip of the queries of one request (SCR-06) |
| IN3 | Suggestions from index advisors, rule-based checks and AI tools are trusted "moderately" or "mostly", never fully. | Survey (both respondents); [25] | Evidence of the real effect before applying | Every suggestion starts as "Not tested"; only a measured verdict changes that (D4, D9) |
| IN4 | Before-and-after checks are informal; few teams evaluate performance regularly and load tests take long to become reliable. | [24]; conversation 1 (fix found by hand, checked in production) | A repeatable check that states how certain it is | Result screen shows runs, spread and the 95% range in plain words (SCR-09) |
| IN5 | Fixes are approved by a tech lead and indexes by a DBA; changes are applied through the normal code process. | BA Section 1.1 (AS-IS), stakeholder table 2.2, conversations | A clear decision step with a reason that others can read later | Decision panel with required reason for rejection (SC3, SCR-09) |
| IN6 | Queries can contain personal data; production must not be touched. | BA Section 2.8; [17] | Confidence that the tool is safe to connect | Values hidden by default; "production database is not touched" note on SCR-07 and SCR-08 |
| IN7 | Known tools show either detection without measured effect or advice based on planner estimates. | Benchmarking of 5 analogs (BA 1.3) | Familiar list-and-detail layout, plus what the analogs lack | Sidebar + list + detail layout; the measured result is the main screen, not an extra (D2) |

### 2.4 Personas
Two personas, built from the sources above. Only roles and experience were recorded, so the personas carry a role
label instead of an invented name and photo. They are **illustrative**: the survey has two answers, and the
personas must be checked again when more answers or the usability sessions (section 9) are available.

**Persona 1. Backend developer who investigates** (from the survey, Table 2.3 of the BA document, and the
conversations with backend developers)

| Attribute | Description |
|---|---|
| Role and experience | Backend developer, 4 to more than 8 years of Java; Spring Boot and Hibernate on PostgreSQL |
| Goal | Get from a slow endpoint to the query and the code behind it quickly; apply only fixes whose effect was measured |
| Typical trigger | A report or an alert that an endpoint is slow |
| Current tools | Hibernate query logging, monitoring and tracing, database statistics, execution plans read by hand, a profiler, code search |
| Pains | Tracing a query to code takes from 15-60 minutes to more than 4 hours (IN1); repeated queries are missed in review (IN2); does not fully trust tool suggestions (IN3) |
| Behaviour | Works from a list sorted by cost; opens details; wants the exact class and method; reads code blocks rather than prose |
| What success looks like | Names the class and method behind the most expensive query and gets a fix with a measured effect |
| Main scenario | SC2 |

**Persona 2. Tech lead who decides** (from the conversations with a tech lead and a principal software engineer,
the stakeholder analysis and [22], [24])

| Attribute | Description |
|---|---|
| Role and experience | Tech lead or principal software engineer (the conversation sample had 5 to 20 years of experience); responsible for quality and regression risk |
| Goal | Approve a fix only with evidence that it helps and does not harm; keep a record of why |
| Typical trigger | A developer asks for a review of a fix |
| Pains | Changes are applied without evidence of their effect (IN4); side effects such as slower writes are noticed late (BA P5); time of the team |
| Behaviour | Looks for the verdict and how certain it is first, then the details; reads numbers, not colours; wants the reason for a decision saved |
| What success looks like | Accepts or rejects a fix in a few minutes with a reason the team can read later |
| Main scenario | SC3 |

**Other roles (not personas).** DevOps engineer (connects the application, SC1; signs in with the Administrator
role, as UC2 requires an administrator account), DBA (adds database copies; checks index suggestions), Administrator
(users, roles, projects). Roles and rights: section 3.3.

## 3. Navigation scheme (information architecture)

### 3.1 Sitemap
![Navigation scheme](diagrams/sitemap.png)

*Figure 3.1. Navigation scheme: sections, main and secondary transitions, dialogs, roles. Source:
`diagrams/sitemap.mmd`.*

### 3.2 Navigation patterns
| Pattern | Where | Why |
|---|---|---|
| **Left sidebar** (main menu) with 7 items: Problems, Fix plan, Fixed, Live, Versions, Project settings, Administration | Every signed-in page | Known from the analogs and developer tools (IN7); all sections one click away; the active item is marked by colour, a bar and `aria-current` |
| **Project switcher** at the top of the sidebar | Every signed-in page | All data belong to one project; switching keeps the same section, so a user comparing projects does not lose their place |
| **List with detail pane** by clicking a problem row: the details (SCR-06) open in a pane to the right of the list; the URL changes, so Back and shared links work | Problems on desktop and wider (from 1024 px, D23) and on an unfolded foldable; three panes (list, details, suggestions) on ultrawide screens | The developer reads the cause and the fixes without losing the list and can step through problems one after another (D2, D19); the row link has a visible name for keyboard and screen reader users |
| **List -> detail** by clicking a table row (the whole row is a link) | Problems on phones and tablets (narrower than 1024 px) and at 200% zoom and more | The fewest clicks to the evidence; the row link has a visible name for keyboard and screen reader users |
| **Breadcrumbs** above the page title | Detail pages | Shows where the user is and gives one-click return (e.g. Problems / Visits loaded one pet at a time / Verify) |
| **Tabs** | Project settings (Connection, Database copies); Administration (Users, Projects) | Related settings without extra sidebar items |
| **Dialogs** (modal) | Register project, Reject, Check live, Cancel verification, Create new key, Add user | Short tasks that must be finished or cancelled; focus is kept inside the dialog |
| **Filters in the URL** | Problems | A filtered list can be shared and the browser Back button works |
| **Bottom tab bar** (phones) and **side rail** (tablets) instead of the sidebar, same destinations and names; Administration only for the Administrator | Every signed-in page under 1024 px (D23) | Thumb reach on phones, room for content on tablets; the main navigation is always visible |
| No swipes, no hidden hover-only menus | Everywhere | Keyboard, screen reader and touch users alike |

Section names are nouns, in the plural for lists (Problems, Versions), the same word is used in
the sidebar, the page title and the breadcrumbs.

### 3.3 Roles and what each one sees
Roles come from `docs/database` (`role` table). A user can have several roles; rights add up.

| Element | Guest | Developer | Tech lead | DBA | Administrator |
|---|---|---|---|---|---|
| Sign in (SCR-01) | yes | - | - | - | - |
| Problems, Fix plan, Fixed, test results (view) | no, redirected to SCR-01 | yes | yes | yes | yes |
| "Add to plan", "Test now", "Test again" | - | yes | yes | yes | hidden unless also Developer |
| "Cancel verification" | - | own verifications | any | own | - |
| "Reject" and "Back to To do" of a problem (ADR 0099, ADR 0107) | - | hidden; reason shown | yes | hidden | hidden |
| Projects on SCR-02 and everything in them (ADR 0073) | - | own and member | own and member | own and member | all |
| Project settings > Connection (setup steps) | - | view, key hidden; own project: "Create new key" | as Developer | as Developer | yes, "Create new key" |
| Project settings > Members (ADR 0073) | - | view; own project: "Add member", "Remove" | as Developer | as Developer | yes |
| Project settings > Database copies | - | view | view | yes, upload and delete | yes, upload and delete |
| "Register project" on SCR-02 | - | yes | yes | yes | yes |
| Administration (sidebar item and pages) | - | hidden | hidden | hidden | yes |
| "Ask AI", "Explain the top problem" and the chat panel (only if the assistant is turned on, ADR 0046, ADR 0083) | - | yes | yes | yes | yes |

Why hide instead of disable: an action a role can never do is hidden, so the screen stays short; an action that the
role can do but that is blocked right now (e.g. "Add to plan" when the test showed no gain) is shown disabled
with the reason next to it, so the user learns the rule (D10). The server checks every action again; a direct
request without the role gets SCR-14 "Access denied" (US7.2).

### 3.4 Screen states
![Page states](diagrams/page-states.png)

*Figure 3.2. States of every data page. Source: `diagrams/page-states.mmd`.*

| State | How it looks | Applies to |
|---|---|---|
| Guest (not signed in) | Only SCR-01; any other address redirects to SCR-01 and returns to it after sign-in | All |
| Signed in | Sidebar, project switcher, account menu (masked name, roles, "Sign out") | All except SCR-01 |
| No project yet | SCR-02 with the empty state E-01 and "Register project" | SCR-02 |
| Loading | Skeleton rows that keep the layout, shown after 300 ms; buttons that started the action show a spinner and are disabled | Lists, details |
| Empty | Short reason and one next action (section 7) | Lists |
| Filled | Data | All |
| Error | Plain reason, "Try again", entered data and filters kept | All |
| Long-running | Progress with steps and time left; page can be left (SCR-08) | Verification |
| Session expired | Message I-02 on SCR-01, then back to the same page | All |

### 3.5 Click depth of key tasks
| Task | Path | Clicks from the Problems page |
|---|---|---|
| Find the code behind the most expensive query (KPI4) | Problems (sorted by share of time) -> place in code is in the first row; details one click | 0-1 |
| Test a fix | Problem row -> "Add to plan" (the test starts by itself) or "Test now" | 2 |
| See a test result | Problem row -> "Details" beside the result | 2 |
| Decide on a fix | Problem row -> "Add to plan" or "Reject" | 2 |
| Connect an application | Project switcher -> All projects -> "Register project" -> name -> "Register" -> "Copy" | 5 (once per project) |

### 3.6 Status lifecycle
![Status lifecycle](diagrams/status-lifecycle.png)

*Figure 3.3. Suggestion and verification statuses as shown in the interface, with database codes. Source:
`diagrams/status-lifecycle.mmd`.*

## 4. Key scenarios

Three scenarios cover the path from connection to decision. Each diagram uses the same legend: blue = screen,
white = action outside the platform, grey diamond = decision, amber = alternative flow, red = error, green =
successful ending. Every screen in the diagrams appears in the navigation scheme (Figure 3.1).

### 4.1 SC1. Connect an application and see the first collected queries
**Actor:** DevOps engineer with the Administrator role. **Goal:** the application sends queries to the platform
without personal values. **Trigger:** the team wants its service checked. **Precondition:** the platform runs; the
application is a Spring Boot 3 or 4 application with Hibernate and PostgreSQL. **Stories:** US7.1, US1.1, US1.4 (UC2).

![SC1](diagrams/sc1-connect-project.png)

*Figure 4.1. SC1 user flow. Source: `diagrams/sc1-connect-project.mmd`.*

| Step | User action | System response | Screen | Why this step |
|---|---|---|---|---|
| SC1.1 | Signs in | Opens SCR-02 (no project yet) | SCR-01 | Projects and keys are protected (NFR5) |
| SC1.2 | Opens the project switcher > All projects | List of projects, "Register project" | SCR-02 | Registration is rare, so it lives on the projects page, not in the sidebar |
| SC1.3 | Selects "Register project", types a name, "Register" | Checks the name; creates the project | SCR-03 | A name is the only required input, so the dialog is short |
| SC1.4 | Copies the access key | Shows the key once, with "Copy" and the 4 settings to paste | SCR-03 (key state) | The key is stored only as a hash and cannot be shown again (ADR 0007) |
| SC1.5 | Adds the starter dependency and settings, restarts the application | - (outside the platform) | SCR-04 shows the steps | Setup without code changes (US1.1) |
| SC1.6 | Waits | "Waiting for the first queries" with time elapsed | SCR-04 | The user knows the platform is listening and when to worry |
| SC1.7 | Selects "Open problems" | First data: number of queries and endpoints; values hidden | SCR-04 -> SCR-05 | Confirms success and privacy (IN6) at the moment the user cares |

Alternative and error flows:
- **SC1-E1** wrong e-mail or password: ERR-01, stays on SCR-01.
- **SC1-E2** name empty, too long or already used: V-04, V-05, ERR-03 under the field; the dialog stays open with the typed name.
- **SC1-A1** dialog closed without copying the key: confirmation C-01; if closed anyway, SCR-04 offers "Create new key" (C-02).
- **SC1-A2** no queries after 60 seconds: the checklist on SCR-04 opens (I-04).
- **SC1-E3** wrong key: the platform rejects the data and stores nothing; the application keeps working and the collector writes a warning to the application log (NFR6). The checklist names this case; the user creates a new key.
- **Successful ending:** SCR-04 shows "First queries received" and links to SCR-05.

### 4.2 SC2. Investigate a slow endpoint and verify a suggestion
**Actor:** Persona 1 (Developer). **Goal:** know which code causes the slowness and whether a fix really helps.
**Trigger:** report that `GET /owners` is slow. **Preconditions:** project connected (SC1); queries collected; a
database copy registered by a DBA. **Stories:** US5.1, US1.2, US2.1, US2.2, US3.1, US3.2, US4.1, US4.2 (UC1).

![SC2](diagrams/sc2-verify-suggestion.png)

*Figure 4.2. SC2 user flow. Source: `diagrams/sc2-verify-suggestion.mmd`.*

| Step | User action | System response | Screen | Why this step |
|---|---|---|---|---|
| SC2.1 | Opens Problems, sets Endpoint = `GET /owners` | Problems of the endpoint sorted by share of time, with type, calls and place in code | SCR-05 | Starts from the user's trigger (an endpoint) and puts the most expensive problem first (US2.4) |
| SC2.2 | Opens the top problem | Query, repeat strip, call path to `OwnerController.processFindForm()`, suggestions marked "Not tested" | SCR-06 | Shows cause and code together (IN1, IN2); suggestions next to the cause |
| SC2.3 | Selects "Verify" on "Load visits in batches" | Form with workload, database copy and runs, prefilled | SCR-07 | Defaults let most users start with one click; the change is shown as a diff |
| SC2.4 | Selects "Start verification" | Queued, then running: 4 steps, time left, "Cancel" | SCR-08 | Verification takes minutes (NFR2); progress keeps trust; the page can be left |
| SC2.5 | Reads the result | Verdict, before and after, speedup, how certain, runs | SCR-09 | The evidence that was missing (IN3, IN4) |

Alternative and error flows:
- **SC2-A1** no problems for the filter: empty state E-04 with "Clear filters".
- **SC2-A2** no suggestion could be generated: I-05 with the reason; the developer continues manually (UC1 4a).
- **SC2-E1** invalid form: V-07 to V-09; no database copy: ERR-05 with a link for a DBA or an administrator.
- **SC2-E2** already running for this suggestion: ERR-06 with a link to the running verification.
- **SC2-A3** user cancels: confirmation C-03; status Cancelled; nothing changed.
- **SC2-E3** verification failed: ERR-10 with the reason in plain words and "Try again"; the production database is untouched.
- **SC2-A4** verdict "No meaningful effect", "Makes it worse" or "Inconclusive": the explanation of the verdict (section 5.8) and what to do next; the suggestion is not shown as an improvement (UC1 7a).
- **Successful ending:** verdict "Improves" with speedup and certainty; the tech lead can decide (SC3).

### 4.3 SC3. Tech lead decides on a tested suggestion
**Actor:** Persona 2 (Tech lead). **Goal:** accept or reject a fix with evidence and a recorded reason.
**Trigger:** a developer asks for a review. **Precondition:** the suggestion has a finished verification.
**Stories:** US4.2, US5.2, US5.3; statuses and transitions of `docs/database`.

![SC3](diagrams/sc3-decide.png)

*Figure 4.3. SC3 user flow before D28 (ADR 0107). Source: `diagrams/sc3-decide.mmd`.*

| Step | User action | System response | Screen | Why this step |
|---|---|---|---|---|
| SC3.1 | Opens a problem of the tab "To do" | Fixes with the result of their tests | SCR-06 | The list says which problem to start with |
| SC3.2 | Opens "Details" of a test | Verdict first, then numbers and runs | SCR-09 | Persona 2 looks for the verdict and its certainty first |
| SC3.3 | Opens "What changed", "Conditions" or "Numbers" | Tabs on the same page | SCR-09 | Evidence on demand without leaving the page (US5.3) |
| SC3.4a | "Add to plan" | The fix is in the plan; the same place now leads to it | SCR-06 or SCR-09 | One decision instead of Accept and Add (D28) |
| SC3.4b | "Reject", required reason, confirm | The problem moves to the tab "Rejected", its fixes leave the plan | dialog | The team sees why it is not fixed |

Alternative and error flows:
- **SC3-A1** not enough evidence (Inconclusive, or the tech lead wants more runs): "Test again" opens SCR-07 with more runs.
- **SC3-E1** a test without a gain: "Add to plan" is disabled, the reason is behind the "i" (prevention).
- **SC3-E3** user without the Tech lead role: "Reject" is not shown; a direct request gets SCR-14 (403).
- **SC3-A2** change of mind: "Take out" of the plan; "Back to To do" of a rejected problem.
- **Successful ending:** the fix is in the plan; the code is changed outside the platform or by a pull request (SCR-19), and the problem ends on the page "Fixed" (SCR-22).

### 4.4 Journey before and after (SC2)
| Stage | Today (BA AS-IS, pain point) | With the platform | Screen |
|---|---|---|---|
| Notice | Alert or complaint; no link to queries | Same trigger | - |
| Find the query | Logs, statistics, copy and paste (P1) | Problems filtered by endpoint, sorted by cost | SCR-05 |
| Find the code | Manual code search, 15 min to 4+ h (P1) | Place in code and call path in the row and details | SCR-05, SCR-06 |
| Choose a fix | Own idea, advisor or AI, unchecked (P3, P4) | Suggestions marked "Not tested" | SCR-06 |
| Check the fix | Ad hoc on staging, single runs (P6) | Repeated runs on a database copy | SCR-07, SCR-08 |
| Decide | Informal | Verdict, certainty, recorded decision | SCR-09 |
| Release | Side effects found later (P5) | Out of scope of the interface; DBA sees index details (US4.4, Could) | - |

## 5. Screens

### 5.1 Screen inventory
Desktop frame 1440 x 900; every screen also adapts to watches, phones, tablets, large, ultrawide and foldable screens
(section 6.4, D23, Figma page 08). "Key" screens are drawn in Figma with
all states; the others are drawn in their filled and empty states.

| ID | Screen | Section | Roles | Scenario steps | Stories | Key |
|---|---|---|---|---|---|---|
| SCR-01 | Sign in | - | Guest | SC1.1 | US7.2, NFR5 | yes |
| SCR-02 | Projects | Project switcher > All projects | All | SC1.2 | US7.1 | - |
| SCR-03 | Register project (dialog, two states: form, access key) | SCR-02 | Administrator | SC1.3, SC1.4 | US7.1 | yes |
| SCR-04 | Project settings, row "Application" (ADR 0109) | Project settings | All; new key: Administrator | SC1.5-SC1.7 | US1.1, US1.4 | yes |
| SCR-05 | Problems | Problems | Signed in | SC2.1 | US5.1, US2.4 | yes |
| SCR-06 | Problem details | Problems | Signed in | SC2.2 | US1.2, US2.1, US2.2, US3.1, US3.2 | yes |
| SCR-07 | Verify suggestion | Problems | Developer, Tech lead, DBA | SC2.3 | US4.1 | yes |
| SCR-08 | Verification progress | Problems | Signed in; cancel: see 3.3 | SC2.4 | US4.1, NFR2 | yes |
| SCR-09 | Test result | Problems; "Details" on SCR-06 and SCR-19 | Signed in; add to the plan: Developer, Tech lead, DBA; reject: Tech lead | SC2.5, SC3.2-SC3.4 | US4.2, US5.2, US5.3 | yes |
| SCR-10 | Suggestions: removed (D28), the address leads to SCR-05 | - | - | - | - | - |
| SCR-11 | Verifications: removed (D28), the address leads to SCR-19 | - | - | - | - | - |
| SCR-12 | Project settings, row "Database copy" (ADR 0109) | Project settings | All; add and delete: DBA, Administrator | SC2-E1 | ADR 0005 | - |
| SCR-13 | Administration > Users | Administration | Administrator | - | US7.2 | - |
| SCR-14 | System pages: Access denied, Not found, Something went wrong | - | Any | SC3-E3 | NFR5 | - |
| SCR-15 | Live: queries as they run, response times per endpoint | Connection state in the project switcher; pill on Problems | Signed in | - | US6.1, ADR 0076, ADR 0112 | - |
| SCR-16 | Display settings: text size 90-150 %, theme (System, Light, Dark), density (Comfortable, Compact), motion (System, Reduce motion); applied at once, saved on the device | Account (`/profile`), card "Display" | Signed in | - | NFR7 (D23) | - |
| SCR-17 | Project settings, row "Members" (ADR 0109) | Project settings | All; add, remove: owner of the project, Administrator | - | ADR 0073 | - |
| SCR-18 | Problem types | Problem types (sidebar, under the project sections; on a phone from Problems) | Any, also without sign-in; counts and assistant: signed in | - | ADR 0084 | - |
| SCR-19 | Fix plan | Fix plan (sidebar, after Problems); "Add to plan" on SCR-06 | Signed in; change: Developer, Tech lead, DBA | - | US5.5, ADR 0091, ADR 0107, ADR 0110 | - |
| SCR-20 | Project settings, row "GitHub" (ADR 0109) | Project settings; "Connect GitHub" on SCR-19 | All; connect: owner of the project, Administrator | - | US5.5, ADR 0092, ADR 0102 | - |
| SCR-21 | Versions: two versions of the application compared | Versions | Signed in | - | ADR 0090 | - |
| SCR-22 | Fixed: fixes that work live and problems that are gone | Fixed (sidebar, after Fix plan); "Fixed" on SCR-19 on an administrator's phone | Signed in | - | US5.5, ADR 0110 | - |

Common to every signed-in screen: the main navigation (sidebar of 200 px on desktop, side rail on
tablets, bottom tab bar on phones, D23), the project switcher and the account menu; page header with breadcrumbs, title (one `h1`) and the main action on the right.

### 5.2 SCR-01 Sign in

> Built version: since ADR 0019 the form is on the Keycloak page; since ADR 0059 SCR-01 shows the product name, one
> status pill (I-01, I-02, ERR-02) and one "Sign in" link. The table below is the original form design.

**Purpose:** let a known user in; nothing else is visible to guests.

| Element | Content (example) | Result of interaction |
|---|---|---|
| Product name and one line | "Query Optimizer. Find slow database queries and test fixes before you apply them." | - |
| E-mail field | label "E-mail address", `autocomplete="username"` | Checked when leaving the field and on submit |
| Password field | label "Password", "Show" toggle, `autocomplete="current-password"` | Toggle shows or hides the text; label changes to "Hide" |
| "Sign in" button (primary) | - | Valid: opens the last project's Problems, or the page the user wanted; invalid: errors below |

Validation and messages: V-01, V-02, V-03 under the fields; ERR-01 and ERR-02 in an error banner above the form;
I-01, I-02 in an info banner. After an error, focus moves to the banner (screen readers read it), then to the
first invalid field. Why no "Forgot password": accounts are created by an administrator inside the organization;
the page says "Forgot your password? Ask your administrator." (D12).

**Figma frames**

![SCR-01 Sign in, default state](figma/screens/SCR-01%20Sign%20in%20-%20Default.png)

*Figure 5.1. SCR-01 Sign in, default state. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=33-8184).*

![SCR-01 Sign in, validation errors V-01 and V-03](figma/screens/SCR-01%20Sign%20in%20-%20V-01%20and%20V-03%20Fields%20empty.png)

*Figure 5.2. SCR-01 Sign in, validation errors V-01 and V-03. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=33-8212).*

![SCR-01 Sign in, error ERR-01](figma/screens/SCR-01%20Sign%20in%20-%20ERR-01%20Wrong%20e-mail%20or%20password.png)

*Figure 5.3. SCR-01 Sign in, error ERR-01. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=33-8290).*

### 5.3 SCR-03 Register project (dialog)
**State "form":** title "Register project"; field "Project name" with hint "Shown to the members of the project. Up
to 100 characters." and counter "12 / 100" (read with the field; announced only at the limit); buttons "Cancel" and "Register" (primary).
- Validation: V-04 (empty or spaces only), V-05 (more than 100 characters: typing is not blocked, the counter turns red and the message appears, so pasted text is not cut silently), ERR-03 (name already used, checked by the server, without regard to letter case).
- "Register": button shows a spinner and is disabled until the response, so a double click cannot create two projects.

**State "access key":** title "Project registered"; warning banner (amber) "Copy the access key now. It is shown
only once and cannot be recovered."; read-only key field with "Copy" button; code block with the 4 settings:

```properties
qopt.enabled=true
qopt.token=<access key>
qopt.collector-url=https://<platform address>
qopt.app-packages=org.springframework.samples.petclinic
```

- "Copy": copies the key; toast S-01 "Access key copied."; button text changes to "Copied" for 2 seconds. If the browser blocks the clipboard: ERR-04.
- "Continue to connection steps" (primary): opens SCR-04. Closing before "Copy" was used: confirmation C-01.
- Why a dialog and not a page: one field and a result; the user stays on the project list they came from (D11).

**Figma frames**

![SCR-03 Register project, validation error V-05 with the red counter](figma/screens/SCR-03%20Register%20project%20-%20V-05%20Name%20too%20long.png)

*Figure 5.4. SCR-03 Register project, validation error V-05 with the red counter. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=32-7654).*

![SCR-03 Register project, access key state with toast S-01](figma/screens/SCR-03%20Register%20project%20-%20Access%20key%20and%20S-01%20Copied.png)

*Figure 5.5. SCR-03 Register project, access key state with toast S-01. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=32-8044).*

### 5.4 SCR-04 Project settings > Connection
**Purpose:** guide setup and confirm that data arrive (SC1.5-SC1.7).

| Block | Content | Result of interaction |
|---|---|---|
| Steps 1-3 (numbered) | 1 Add the dependency (Maven, `qopt-spring-boot3-starter` or `-boot4-starter`); 2 Set the 4 settings (as above, key masked `qopt_••••3f9a`); 3 Restart the application | "Copy" on each code block (S-02) |
| Next step | Waiting: "Do the 3 steps below in Spring PetClinic" and "Waiting 0:42"; after 60 s: I-04; then "Spring PetClinic is connected" with S-03 and "Open problems"; stopped: "Start … and open any page"; old key: "Put the new access key in …" with the number of refused requests | Checked every 5 seconds (polling the connection state) |
| Access key (closed row) | Last 4 characters; owner: "Create new key" (secondary, danger text) | Confirmation C-02, then SCR-03 key state |
| "i" of the row | "Sends its queries, so problems can be found. Values inside them, such as e-mail addresses, are replaced by ? first." | - |

**Figma frames** (before D29)

![SCR-04 Project settings > Connection, waiting for the first queries](figma/screens/SCR-04%20Connection%20-%20Waiting%20%28Developer%29.png)

*Figure 5.6. SCR-04 Project settings > Connection, waiting for the first queries. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=34-8529).*

![SCR-04 Project settings > Connection, success S-03](figma/screens/SCR-04%20Connection%20-%20S-03%20First%20queries%20received.png)

*Figure 5.7. SCR-04 Project settings > Connection, success S-03. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=34-8863).*

### 5.5 SCR-05 Problems
**Purpose:** answer "what is slow and where in the code" in one view (SC2.1, KPI4).

| Element | Content (example) | Result of interaction |
|---|---|---|
| Header, one row (D27, ADR 0100) | "Problems", status tabs, search, "Filters", "Explain the top problem" | "Filters" opens Endpoint, Type and Period over the page; Esc or a press outside closes it |
| Problem queries chart | queries per hour or day | The mouse shows hour or day and value; a click opens Live for the period |
| Filters | Endpoints: one or more, `GET /owners`; Type: All / Repeated queries (N+1) / Full table scan; Tabs with counts: To do / In plan / Rejected; Period (open problems that are not in the plan): 24 hours / 7 days / 30 days | Each change reloads the table and updates the URL; focus stays on the filter; a filter that is set has a chip with "x" and is counted on the button; "Clear filters" appears when any filter is set |
| Table columns | Type (chip), Problem (title + one-line summary), Place in code (monospace, `OwnerController.processFindForm()`), Runs (1,840), Share of SQL time (bar + "62%", or "Not measured"), Status | Sort by Share of SQL time (default, descending) or Runs; header buttons announce the sort order |
| Row | "Visits loaded one pet at a time - 14 repeated queries per request"; the endpoint under the title | Whole row opens SCR-06; the title is the link for keyboard users |
| "Start here" (To do), "Continue in the Fix plan" (In plan) | The problem with the best tested fix; one bright button | SCR-06, SCR-19 |
| Group (D30, D31) | An endpoint with several problems is a heading with its problems under it on one line; "Too many queries per request" is that heading where there is one; the tabs count the problems | The heading folds; each row opens its problem |
| Tab "Rejected" | Problem, reason, who and when | "Back to To do" (tech lead) |
| Rows with one cause | the finding closest to the cause first, the others below it with "Same cause as above" (ADR 0074, 0085) | - |
| Setup steps (until all are done) | Connect the application, Add a database copy, Test a fix | SCR-04, SCR-12, SCR-06 |
| Banner (only without a database copy) | I-03 | Link to SCR-12 |
| Detail pane (when a problem is selected) | The table narrows to a short list (type icon, title, endpoint, one number), SCR-06 fills the rest; the header stays, the banners hide (D26, ADR 0081) | "Close details" or Esc closes the panel and returns focus to the row; arrow keys Up and Down on a focused row select the previous or next problem |

Example rows: N+1 "Visits loaded one pet at a time", `OwnerController.processFindForm()`, 1,840 calls, 62%; Full table
scan "Owners searched without an index", `OwnerRepository.findByLastNameStartingWith()`, 1,840 calls, 31%.

Why a detail pane: the developer usually checks the two or three most expensive problems in a row; the pane keeps the
list and its filters visible, so no page change and no Back step is needed between problems (D19).

States: loading (5 skeleton rows), empty E-03 (no data yet), E-04 (filters match nothing), E-05 (no problems
found; below the 30-day period it offers "Show the last 30 days"), error ERR-11. Why the share of time is a bar plus a number: the bar gives order at a glance, the number is
the exact value and does not rely on colour (D6).

**Figma frames**

![SCR-05 Problems, filled](figma/screens/SCR-05%20Problems%20-%20Filled.png)

*Figure 5.8. SCR-05 Problems, filled. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=22-17).*

![SCR-05 Problems with a problem selected and the detail pane open](figma/screens/SCR-05%20Problems%20-%20Problem%20selected.png)

*Figure 5.9. SCR-05 Problems with a problem selected and the detail pane open. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=22-262).*

![SCR-05 Problems, loading skeleton](figma/screens/SCR-05%20Problems%20-%20Loading.png)

*Figure 5.10. SCR-05 Problems, loading skeleton. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=22-702).*

![SCR-05 Problems, empty state E-04](figma/screens/SCR-05%20Problems%20-%20E-04%20Filters%20match%20nothing.png)

*Figure 5.11. SCR-05 Problems, empty state E-04. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=22-955).*

![SCR-05 Problems, error ERR-11](figma/screens/SCR-05%20Problems%20-%20ERR-11%20Could%20not%20load.png)

*Figure 5.12. SCR-05 Problems, error ERR-11. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=22-1163).*

### 5.6 SCR-06 Problem details
**Purpose:** show the cause, the code and the possible fixes together (SC2.2).

Shown as the wide panel of SCR-05 (from 1024 px) or as a full page (narrower window, zoom 200% and more, link with
`view=full`). Content and order are the same; the full page adds "‹ Problems", "1 of 6" and the next problem (ADR 0081).

| Block | Content (example) | Result of interaction |
|---|---|---|
| Header | Chip "Repeated query", endpoint, headline in words: "The same query runs 14 times in one request" | "Ask AI" and "Close details" |
| Path | Choose a fix, Test (advised), Change the code, Check live; done steps have a check mark, coming ones a dashed circle | - |
| Fix | Each fix as a code block with its test below it: "4.6× faster", "Not tested yet", the running step, or "Can't be tested on a copy. After the change, check it in the running app."; several fixes: one is chosen | "Details" (SCR-09), "Test now" |
| Decision, on the left under the fix | "Add to plan" (green), "Reject" (red, tech lead) | The fix joins the plan and its test starts; "Reject" asks for the reason (V-23, V-11), then S-11 |
| In the plan | "In the plan" | "Open Fix plan", "Take out" |
| Rejected | The reason; who and when behind the "i" | "Back to To do" (tech lead) |
| Fixed | What fixed it, before and after | - |
| How bad is it | One picture per type: strip of the queries of one request, scale "up to 20 is normal", rows read against rows used; share of the database time where it says something | "i" explains the numbers |
| To fix this, fix 2 problems (too many queries only, D30) | One line per problem: name, "12 of 24 queries", "In the plan" or "Not in the plan"; the rest as "Other queries, no problem found" | "Add to plan" (one fix), "Choose a fix" (several), "Open Fix plan" |
| Part of (a problem of a group) | "Part of: Too many queries per request" | Opens the group |
| Where in the code | Call path from the endpoint to the mapping: `OwnerController.processFindForm()` └ `Pet.visits @OneToMany(fetch = EAGER)`; the recorded line | "Copy"; "Open in GitHub" with a connected repository (ADR 0106) |
| Related problems | Links to the other findings of the query or of the missing index; the lead has "likely cause" (ADR 0074) | Opens that problem |
| SQL and raw numbers (closed) | SQL, requests measured, runs in total, average database time per request, execution plan | "Copy" |
| AI assistant (only if turned on) | "Ask AI" opens it beside the details in place of the list, on a phone in place of the content; answers labelled "Generated, not tested" | Output never becomes a suggestion without verification (US3.4) |

Mockups: [mockups/problem-card](mockups/problem-card/README.md). The Figma frames below show the design before D26.

Prevention: a fix without a gain cannot go into the plan; without a database copy the test line says "Needs a database copy" with a link; no suggestion: I-05.

One index can address several problems (ADR 0034): its card appears under each of them and adds the line "Also addresses N other problems: Problem 8, Problem 11. One verification and one decision cover all of them." with links to those problems.

**Figma frames**

![SCR-06 Problem details, N+1 problem with suggestions](figma/screens/SCR-06%20Problem%20details%20-%20N%2B1%20with%20suggestions.png)

*Figure 5.13. SCR-06 Problem details, N+1 problem with suggestions. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=23-1285).*

### 5.7 SCR-07 Verify suggestion
**Purpose:** start a fair test with as little input as possible (SC2.3).

| Element | Content (example) | Rule | Message |
|---|---|---|---|
| Change | Diff of `Pet.java` with `+ @BatchSize(size = 20)`; chips "Fix repeated queries", "Not tested" | - | - |
| Expected effect | "21 -> 8 queries per request (estimate, not a measurement)" | Shown only when an estimate exists | - |
| Workload (select) | "Recorded executions of the query, last 24 hours - 1,840 executions", values hidden | Required; must contain at least 1 execution of the query | ERR-07 |
| Database copy (select) | "petclinic-copy, 2026-10-29 - 0.8 GB" | Required; options only from this project | V-09; none registered: ERR-05 |
| Scenario (select) | "Default settings", or "Version 2: twenty runs, 30 Nov 2026" | Default settings preselected; options are the suggestion's stored versions (ADR 0042) | - |
| Edit scenario (button, DEVELOPER, TECH_LEAD, DBA) | Opens a JSON editor with the selected version, else the scenario of the last verification; "Save as new version" stores it and selects it | The server checks the schema and that the change is the suggestion's | The server's messages as a list; without a draft: "No draft yet: run one verification with the default settings, then edit the scenario it used." |
| Runs per variant (number with - and + buttons) | 10 | Whole number from 10 to 50; default 10; replaced by "Runs per variant: 20 (from version 2)" when a version is selected | V-07, V-08; hint "More runs give a more certain result but take longer." |
| What happens (side panel) | 1 Start a fresh database copy; 2 Prepare it without and with the change; 3 Run the workload 10 times each way, in random order; 4 Compare and compute the verdict | Numbers update with "Runs per variant" | - |
| Safety note | Shield icon + "The production database is not touched." | Always shown | - |
| Buttons | "Cancel" (back to SCR-06), "Start verification" (primary) | Disabled with spinner while sending | ERR-06, ERR-08 |

Why only three inputs by default: other settings (warm-up runs, CPU and memory limits, added network delay) are fixed
by ADR 0005 and shown read-only on the result under "Conditions of the run", so two results stay comparable (D8). A
user who needs other settings stores a scenario version (ADR 0042); the version is referenced by the result, so a
result with changed settings is recognisable. The editor is plain JSON, not a form generated from the schema; the
Figma frames show the form without it.

**Figma frames**

![SCR-07 Verify suggestion, prefilled](figma/screens/SCR-07%20Verify%20suggestion%20-%20Prefilled.png)

*Figure 5.14. SCR-07 Verify suggestion, prefilled. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=26-2127).*

![SCR-07 Verify suggestion, validation error V-08](figma/screens/SCR-07%20Verify%20suggestion%20-%20V-08%20Runs%20out%20of%20range.png)

*Figure 5.15. SCR-07 Verify suggestion, validation error V-08. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=26-2491).*

![SCR-07 Verify suggestion, error ERR-05 (DBA view)](figma/screens/SCR-07%20Verify%20suggestion%20-%20ERR-05%20No%20database%20copy%20%28DBA%29.png)

*Figure 5.16. SCR-07 Verify suggestion, error ERR-05 (DBA view). [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=26-3028).*

### 5.8 SCR-08 Verification progress
| State (database code) | Content | Actions |
|---|---|---|
| Queued (`QUEUED`) | "Waiting for a free worker. 1 verification ahead." | "Cancel verification" |
| Running (`RUNNING`) | Step list with the current step marked (icon + "In progress" text), progress bar "Step 3 of 4: Running the workload, run 6 of 20" (runs of both variants, ADR 0103), "About 2 min left" | "Cancel verification" -> C-03 |
| Finished (`DONE`) | Opens SCR-09 automatically; screen readers hear "Verification finished. Verdict: Improves." | - |
| Failed (`FAILED`) | ERR-10 with the stored reason | "Try again" (SCR-07 prefilled), "Back to problem" |
| Not started (`REFUSED`) | ERR-12 with the stored reason | "Back to problem" |
| Cancelled (proposed `CANCELLED`, open decision O1) | I-07 | "Verify again" |

Always visible: "You can leave this page. The test continues, its result appears with the fix." and "The production database is not touched." Progress updates every 5 seconds; if the platform
cannot be reached, banner ERR-13 is shown and polling continues. Progress changes are announced politely
(`aria-live="polite"`), only when the step changes, not on every run.

**Figma frames**

![SCR-08 Verification progress, running step 3 of 4](figma/screens/SCR-08%20Verification%20progress%20-%20Running%20step%203%20of%204.png)

*Figure 5.17. SCR-08 Verification progress, running step 3 of 4. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=27-3574).*

![SCR-08 Verification progress, error ERR-10](figma/screens/SCR-08%20Verification%20progress%20-%20ERR-10%20Failed.png)

*Figure 5.18. SCR-08 Verification progress, error ERR-10. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=27-3854).*

### 5.9 SCR-09 Test result
**Purpose:** answer "does the fix help, how much, how sure" first, then show the evidence (SC2.5, SC3).

Layout (ADR 0069): one column. The fix, the answer and the decision are visible together without scrolling; the
evidence is one click below them.

| Block | Content (example) | Result of interaction |
|---|---|---|
| Header | Breadcrumb "Problems / the problem / Test"; title = the fix, "Load visits in batches" | - |
| Fix | `@BatchSize(size = 20) on Pet.visits` in monospace | "Copy the fix" copies it (S-02) |
| Answer | Verdict chip "Faster" (icon + text); "4.6x faster", the inverse of the ratio of geometric means; two bars to the medians, 14.2 ms and 3.1 ms, with one dot per run | "i" opens the 95% range, the verdict sentence and how the speedup is measured |
| Next step, on the left under the answer | The same pair as on SCR-06, see below | - |
| Numbers | Time of one request: Typical request (median), Slow request (95th percentile); Queries per request, Baseline variation, each with "was" or its limit; Measured runs (table, collapsed) | Expands in place |
| What changed | One request before and after (ADR 0108): each replayed query with how often it runs, its time and a bar, and the total. PostgreSQL plans (closed): execution plans before and after side by side, as trees: one pair per replayed statement (for an N+1 fix the child statement against the batch), each node with its estimated cost and rows and, for plans recorded with `EXPLAIN (ANALYZE, BUFFERS)` after the measured runs (ADR 0044), actual time, rows, loops and shared buffers; nodes that differ marked "Changed", "Only before" or "Only after" in text (US5.3, ADR 0043) | "Show JSON" |
| Conditions | Copy, workload (the replayed period), runs, requests per run, seeds, CPU, memory, PostgreSQL version of the copy and of the test, time of an empty query | - |
| History | "Tested by D. K., 23 Nov 2026, 10:12", newest first | - |
| Safety note | "Tested on a copy. The production database was not touched." | - |

Numbers, What changed, Conditions and History are tabs; on a phone they are sections that open in place. The open one is in
the URL (`?show=plans`).

| Verdict | Large line | Line under it |
|---|---|---|
| Improves | "4.5x faster" | "95% range 4.3x to 4.8x" |
| No meaningful effect | "About the same" | "95% range 0.98x to 1.03x" |
| Makes it worse | "1.3x slower" | "95% range 1.2x to 1.4x" |
| Inconclusive | the range, "0.9x to 1.2x" | "Could be slower or faster" |

| State | Buttons |
|---|---|
| Improves | "Add to plan" (green), "Reject" (red, tech lead) |
| Inconclusive | "Test again with 40 runs" (the runs the verdict needs) or "Test again"; "Reject" |
| No effect or worse | "Choose another fix"; "Reject" |
| In the plan | "Open Fix plan" |
| Fixed or rejected | "Open the problem" |

Verdict texts (chip + sentence + next step):

| Verdict | Chip (colour + icon) | Sentence | Next step offered |
|---|---|---|---|
| Improves | green, check | "The change makes the query faster, and the measurements are consistent enough to be sure." | "Add to plan" |
| No meaningful effect | grey, equals sign | "The change does not make a noticeable difference: less than 5% faster or slower." | "Choose another fix" |
| Makes it worse | red, arrow up | "The change makes the query slower. Do not apply it." | "Choose another fix"; Tech lead: Reject |
| Inconclusive | amber, question mark | "The 95% range is too wide to decide." | "Test again" |

Dialog **Reject:** "Reject this problem?"; field "Reason" (required, 10-500 characters; V-23, V-11); buttons "Reject"
(danger) / "Cancel"; success S-11. The Figma frames below show the design before D28.

**Figma frames**

![SCR-09 Verification result, Improves, tech lead view: the answer, the decision, the evidence tabs](figma/screens/SCR-09%20Verification%20result%20-%20Improves%20%28Tech%20lead%20view%29.png)

*Figure 5.19. SCR-09 Verification result, Improves, tech lead view: the answer, the decision, the evidence tabs. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=29-4442).*

![SCR-09 Verification result, Inconclusive: no Accept, I-08 behind the i](figma/screens/SCR-09%20Verification%20result%20-%20Inconclusive%20%28I-08%29.png)

*Figure 5.20. SCR-09 Verification result, Inconclusive: no Accept, I-08 behind the i. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=29-5238).*

![SCR-09 Verification result, Reject dialog with validation error V-10](figma/screens/SCR-09%20Verification%20result%20-%20Reject%20dialog%20V-10.png)

*Figure 5.21. SCR-09 Verification result, Reject dialog with validation error V-10. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=29-5805).*

![SCR-09 Verification result, measured runs open](figma/screens/SCR-09%20Verification%20result%20-%20Details%20expanded.png)

*Figure 5.22. SCR-09 Verification result, measured runs open. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=29-7158).*

### 5.10 Other screens (short)
| Screen | Content | Empty |
|---|---|---|
| SCR-02 Projects | Name, Application (state), Open problems, Next: "Connect the application", "Check the connection", "Choose fixes" or "Open Live"; row → SCR-05 | E-01 |
| Project report (ADR 0045) | period 24 h / 7 d / 30 d; totals of problems, suggestions, verdicts; tables of the period; "Download CSV" (column `section`), "Print"; lists cut at 200 items and the page says so | - |
| SCR-12 Database copies (ADR 0078, [mockup](mockups/database-copies/README.md)) | File, PostgreSQL, Size, Added; DBA and Administrator: "Choose file" or a drop (progress, "Upload interrupted." and continue, "Cancel"), "Add" for a file of the server folder, whose path is shown, the `pg_dump` command, "Delete" (asks once, in the row); V-12, V-16, ERR-14, ERR-15, ERR-20 to ERR-22, S-08, S-09; neither upload nor folder → I-10 | E-08 |
| SCR-13 Users | Name, E-mail, Roles, Active, Last sign-in; "Add user" (V-01, V-02, ERR-16, V-13, V-14, V-15); "Deactivate" (C-05; own account I-09); "Change roles" (ADR 0038: V-14, I-14; own account keeps Administrator, I-13 / 409 `OWN_ACCOUNT`; toast "Roles changed.") | - |
| First-visit tour (ADR 0057) | opens once per user and browser on the first signed-in page; highlights the project switcher, each section and the account menu; "Connect your project" lists the three connection steps and links to SCR-04; "Skip tour" / Esc closes; "Take the tour" in the account menu reopens | - |
| SCR-15 Live | Period (5 min to All time); types as buttons with their colours (All, HTTP, Kafka, Temporal, Jobs, Async and others that have queries) and Source (All, Application, Tests); a dark panel with Queries, Average, In the database and Failed queries (one type also: failed requests, messages, activities or jobs, Temporal retries and wait in queue, unread Kafka messages; only if the application reports them, ADR 0113), and each query of the last minute as a moving dot: later to the right, slower to the top, failed in red; pointing at a dot shows its query. One type filters the dots, the figures and the list (ADR 0112, mockup: [`live-monitoring`](mockups/live-monitoring/README.md)). **Queries**: by total time, average or number of runs; a row opens to the whole SQL, its place in the code and links to its problems and endpoint. **Endpoints**: requests, average as a database and application bar, p95, total SQL time, marks "3 failed", "New" and "SQL 2.4× longer", links to problems and suggestions; a row opens the endpoint beside the list, on phones in its place, with the queries of a typical and of the slowest run on a time axis and their average (ADR 0101, mockup: [`run-queries`](mockups/run-queries/README.md)). Before the first request: "No requests yet" with "Connect" (SCR-04). First version: [`live-page`](mockups/live-page/README.md) |
| SCR-17 Members | Name, E-mail (both masked, own in clear), Access (Owner, Member), Added; owner and administrators: "Add member" (V-01, V-02, V-17, S-06), "Remove" (C-06, S-07; not for the owner) | E-09 |
| SCR-18 Problem types | List of every check by group with search and "All / Found in this project"; description: example now and after the fix, typical fix; behind "i": found when, how the fix is checked, link to the open problems; "Ask AI" opens the assistant beside it (ADR 0083). [Mockup](mockups/problem-types/README.md) | "Nothing found." |
| SCR-19 Fix plan (first [mockup](mockups/fix-plan/README.md), before D28) | The path with the number of fixes per step; one list of the fixes by request (D30): title, state ("Not tested" with "Test first", "Test: 4.6× faster", "Can't be tested"), "Show the change"; under it "Create pull request in GitHub" and "Copy prompt for AI agent" for the ticked fixes (D31) and "1 fix is not tested."; the pull request with its checks, "Merged, waiting for the new version", "Check live" with the page to open and how many requests came. "Check live" asks "Is the new code running with this fix?"; "Not in the code yet" takes it back; "Remove from plan" has "Undo". A fix that works live moves to SCR-22 (S-12) | E-10, I-03 |
| SCR-22 Fixed | Problem, what fixed it (pull request or person), before and after, when; "The problem is back" when the running version lost the fix (ADR 0114); one row per fix, newest first; row → SCR-06 | E-04 |
| SCR-20 GitHub (path: Choose the repository, Merge the setup pull request, Ready) | Not connected: "Connect GitHub", then Repository from the list (V-19, V-24), "Connect" (S-10), "Add repositories"; without a GitHub App of the platform: token form (V-18 to V-21). Connected: repository, base branch, "Disconnect" (C-07). Workflow: Runner "GitHub" or "Own runner" with Labels (V-22), "Create pull request", then "1. Add Claude key" and "2. Merge pull request"; later "Change runner" | - |
| SCR-21 Versions | Before, After and Runs (Tests, In use), kept in the address; one line with how many became slower, and "Two test runs" or "Measured in use" with I-21 or I-22; per request, job or listener, in two groups, "Look at these first" and "Nothing to do": queries before and after, time per run as a database and application bar, verdict with its 95 % range. Too few runs: no verdict. "Verified in a test" with I-23 comes first when such a test exists (ADR 0093): per scenario the result (Same, or the fields that differ), and the changed queries on demand; "Not tested" with I-24. [Mockup](mockups/versions/README.md) | E-11, E-12 |
| SCR-14 System pages | ERR-17 Access denied (403), ERR-18 Not found (404), ERR-19 Something went wrong (500); one button back to Problems | - |

**Figma frames**

![SCR-02 Projects, empty state E-01 (Administrator)](figma/screens/SCR-02%20Projects%20-%20E-01%20No%20projects%20%28Administrator%29.png)

*Figure 5.23. SCR-02 Projects, empty state E-01 (Administrator). [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=32-7227).*

### 5.11 Message catalogue
Rules for every message: says what happened and what to do next; no codes or stack traces except a reference
number on SCR-14; no blame ("you entered..."); placed next to its cause; announced to screen readers (errors with
`role="alert"`, others with `aria-live="polite"`).

**Validation (V)**, shown under the field, field border red, icon before the text:

| ID | Screen and field | Rule | Text |
|---|---|---|---|
| V-01 | SCR-01, SCR-13 E-mail | Required | "Enter your e-mail address." (SCR-13: "Enter the user's e-mail address.") |
| V-02 | SCR-01, SCR-13 E-mail | Form name@domain.tld, at most 254 characters | "Enter the e-mail address in the format name@example.com." |
| V-03 | SCR-01 Password | Required | "Enter your password." |
| V-04 | SCR-03 Project name | Required, not only spaces | "Enter a project name." |
| V-05 | SCR-03 Project name | At most 100 characters | "Use at most 100 characters. Now: 112." |
| V-07 | SCR-07 Runs per variant | Required | "Enter the number of runs." |
| V-08 | SCR-07 Runs per variant | Whole number 10-50 | "Enter a whole number from 10 to 50. At least 10 runs are needed for a reliable verdict." |
| V-09 | SCR-07 Database copy | Required | "Select a database copy." |
| V-11 | SCR-06, SCR-09 Note or reason | At most 500 characters | "Use at most 500 characters. Now: 534." |
| V-12 | SCR-12 File | `pg_dump` custom format | "This file is not a pg_dump custom-format file. Create it with pg_dump -Fc and try again." |
| V-13 | SCR-13 Full name | Required, not only spaces, at most 200 characters | "Enter the user's full name." |
| V-14 | SCR-13 Roles | At least one | "Select at least one role." |
| V-15 | SCR-13 Temporary password | At least 7 characters, a Latin letter and a symbol | "Use at least 7 characters with a Latin letter and a symbol." |
| V-16 | SCR-12 server folder | File is still in the folder | "{name} is no longer in the server folder." |
| V-17 | SCR-17 E-mail | An active account has it | "No active account has this e-mail address. The person must sign up first." |
| V-18 | SCR-20 Repository | Format owner/name | "Enter the repository in the format owner/name." |
| V-19 | SCR-20 Repository | GitHub knows it | "GitHub does not find this repository, or it may not be written to." |
| V-20 | SCR-20 Token | Not empty | "Enter the token." |
| V-21 | SCR-20 Token | GitHub accepts it | "GitHub refuses this token. It needs write access to Actions, Contents, Pull requests and Workflows." |
| V-22 | SCR-20 Labels | Labels of letters, digits, "-", "_", "." | "Enter labels of letters, digits, "-", "_" and ".", separated by commas." |
| V-23 | SCR-06 Reason of "Won't fix" | Required, at least 10 characters | "Write why the team will not fix it (at least 10 characters)." |
| V-24 | SCR-20 Repository | One is chosen | "Choose a repository." |

**Errors (ERR)**, shown in an error banner at the top of the form or page unless stated:

| ID | Where | Cause | Text |
|---|---|---|---|
| ERR-01 | SCR-01 | Wrong e-mail or password | "The e-mail address or password is incorrect. Check them and try again." |
| ERR-02 | SCR-01 | Deactivated account (after a correct password) | "Your account is deactivated. Ask an administrator to activate it." |
| ERR-03 | SCR-03, under the field | Name used (any letter case) | "A project named "Spring PetClinic" already exists. Choose another name." |
| ERR-04 | SCR-03 | Clipboard blocked | "Could not copy automatically. Select the key and press Ctrl+C (Cmd+C on Mac)." |
| ERR-05 | SCR-07 | No database copy in the project | "This project has no database copy, so the suggestion cannot be tested. Ask an administrator or a DBA to add one in Project settings > Database copies." (who may add one sees the button "Add database copy") |
| ERR-06 | SCR-07 | Verification of this suggestion already queued or running | "This suggestion is already being verified." + link "Open the running verification" |
| ERR-07 | SCR-07, under Workload | No recorded execution in the period that can be replayed | "No recorded execution of this query in the selected period can be replayed. Choose a longer period." |
| ERR-08 | SCR-07 | Role missing | "You do not have permission to start a verification. Ask an administrator for the Developer role." |
| ERR-10 | SCR-08 | Failed | "The verification stopped: {reason}. The production database was not touched." Example reason: "the database copy could not be started because the platform has less than 2,048 MB of free memory." |
| ERR-11 | Lists | Server or network error on load | "Could not load the problems. Check your connection and try again." + "Try again" (the noun follows the page) |
| ERR-12 | SCR-08 | Refused before start | "The verification did not start: {reason}." Example: "the database copy is no longer available." |
| ERR-13 | Any page, top banner | Platform unreachable during polling or an action | "Connection to the platform lost. We will keep trying; your input is kept." |
| ERR-14 | SCR-12 | Same file already registered | "This project already has this copy." |
| ERR-15 | SCR-12 | PostgreSQL version the platform cannot restore | "The platform cannot restore a copy of this PostgreSQL version. Supported: 9.2 to 18." |
| ERR-16 | SCR-13, under E-mail | E-mail used (any letter case) | "A user with this e-mail address already exists." |
| ERR-17 | SCR-14 | 403 | "You do not have permission to open this page. Ask an administrator if you need access." |
| ERR-18 | SCR-14 | 404 | "This page does not exist or was removed." |
| ERR-19 | SCR-14 | 500 | "Something went wrong on our side. Try again in a minute. If it happens again, give your administrator this reference: 7F3A-21C9." |
| ERR-20 | SCR-12 | Too little free disk space for the upload | "The server has not enough free space for this file." |
| ERR-21 | SCR-12 | Delete while a verification uses the copy | "A verification uses this copy. Delete it when the verification has ended." |
| ERR-22 | SCR-12 | File over the limit of an upload | "{name} is 6.4 GB, the limit is 2 GB" + "Choose another file, or do one of these:" (leave out data of log tables; the server folder) |

**Information (I), success (S), empty (E), confirmation (C):**

| ID | Where | Text |
|---|---|---|
| I-01 | SCR-01 | "Signed out" |
| I-02 | SCR-01 | "Session expired" |
| I-03 | SCR-05 banner | "Full table scans are not checked because this project has no database copy. An administrator or a DBA can add one in Project settings > Database copies." |
| I-04 | SCR-04 after 60 s | "No queries yet. Check: the access key in qopt.token; qopt.enabled=true; the collector address in qopt.collector-url is reachable from the application; the application was restarted. If the key is wrong, the application log shows a warning from the collector." |
| I-05 | SCR-06 | "This fix cannot be tested automatically: {reason}." |
| I-18 | SCR-06, next to a disabled "Verify" | "Needs the Developer, Tech lead or DBA role." + "Change roles" (Administrator) |
| I-07 | SCR-08 | "Verification cancelled. Nothing was changed. You can start it again." |
| I-09 | SCR-13 | "You cannot deactivate your own account." |
| I-20 | SCR-12, uploads off | "Upload is not available on this server yet." |
| I-10 | SCR-12 | "Adding database copies is off on this platform: set QOPT_SNAPSHOT_UPLOAD_DIR or QOPT_SNAPSHOT_DIR." |
| I-11 | Any screen under 320 px (watch) | "Status only. Open on a larger screen to act." |
| I-13 | SCR-13 "Change roles", own account | "Your own account keeps the role Administrator." |
| I-14 | SCR-13 "Change roles" | "The user is signed out and signs in again with the new roles." |
| I-15 | SCR-15, "i" of the dots | "Each dot is one query: later to the right, slower to the top, failed in red. The figures are those of the period." Many queries: "{shown} of {executions} dots are drawn; the slowest are always among them." |
| I-16 | SCR-15, stream down | Title "Live data is unavailable." Text: "Reconnecting automatically. The figures below are from {time}." |
| I-17 | SCR-15, stream down before any figures | Title "Live data is unavailable." Text: "Reconnecting automatically." |
| I-21 | SCR-21, "i" of "Two test runs" | "Runs of your tests, recorded one after the other. Machine and load may have differed, so this is not a proof." |
| I-22 | SCR-21, "i" of "Measured in use" | "Normal runs of both versions. Data and load may have differed, so this is not a proof." |
| I-23 | SCR-21, "i" of "Verified in a test" | "Both versions ran the same scenarios on one machine with the same data, in random order. The result was compared as well." |
| I-24 | SCR-21, "i" of "Not tested" | "Recorded work that sends one of the changed queries, but no test ran it." |
| I-25 | SCR-15, "i" of "Queries" | "Typical and Slowest are one recorded run each: a bar shows when the query ran, exact to a millisecond, and the gaps are the application. Average is over the last {runs} runs of the period." |
| I-26 | Any page, top banner, while the web server answers instead of the platform | "Query Optimizer is being updated. This page loads by itself in a few minutes." |
| I-12 | SCR-09 | "This suggestion was merged into another suggestion with the same index. Verify and decide that one." with the link "Open the current suggestion", in place of the decision panel (duplicates merged by migration V20, ADR 0034) |
| S-01 | SCR-03 toast | "Access key copied." |
| S-02 | Code blocks | "Copied." |
| S-03 | SCR-04 | "First queries received: 1,840 queries from 6 endpoints. Values inside queries are hidden." |
| S-06 | SCR-17 toast | "Member added." |
| S-07 | SCR-17 toast | "Member removed." |
| S-08 | SCR-12 | "Copy added. Suggestions can be verified now." |
| S-09 | SCR-12, screen readers | "Copy deleted." |
| S-10 | SCR-20 toast | "Repository connected." |
| S-11 | SCR-06, SCR-09 toast | "Rejected. You can bring it back from the Rejected tab." |
| S-12 | SCR-19 toast | "A fix works live. It moved to Fixed." |
| E-01 | SCR-02 | "No projects yet. Register a project to connect your first application." + "Register project" |
| E-03 | SCR-05 | "No queries collected yet. Connect your application to start." + "Open connection steps" |
| E-04 | SCR-05 | "No problems match these filters." + "Clear filters" |
| E-05 | SCR-05 | "No problems found in the queries of the selected period." |
| E-08 | SCR-12 | "No database copy" + "Ask an administrator or a DBA to upload one."; who may add one sees the drop zone instead |
| E-09 | SCR-17 | "No members yet." |
| E-10 | SCR-19 | "The plan is empty. Add fixes from a problem." |
| E-11 | SCR-21 | "No versions yet" "Set qopt.app-version in the application and run it or its tests." |
| E-12 | SCR-21 | "Only {version} has runs. The comparison appears with the next version." "No runs of this kind yet." "These versions have no runs to compare." |
| C-01 | SCR-03 | "Close without copying the key? You will need to create a new key, and the application will need the new one." "Go back" / "Close anyway" |
| C-02 | SCR-04 | "Create a new access key? The current key stops working at once. Applications using it stop sending data until you update their settings." "Create new key" (danger) / "Cancel" |
| C-03 | SCR-08 | "Cancel this verification? Measurements made so far are discarded." "Cancel verification" (danger) / "Keep running" |
| C-05 | SCR-13 | "Deactivate this user? They cannot sign in, and their history is kept." "Deactivate" (danger) / "Cancel" |
| C-06 | SCR-17 | "Remove {name}? They no longer see this project." "Remove" (danger) / "Cancel" |
| C-07 | SCR-20 | "Disconnect the repository? The access to it is deleted here. Open pull requests stay in GitHub." "Disconnect" (danger) / "Cancel" |

## 6. Visual style and component library

### 6.1 Principles
1. **Evidence first.** The verdict and the numbers that support it are the largest elements on result screens; decoration is absent.
2. **Calm by default, colour for meaning.** Neutral greys for structure; colour only for status (verdict, type, error). The one accent colour is used only for the primary action and the focus ring; selection and progress marks are neutral (D20).
3. **Never colour alone.** Every status has text and an icon or pattern as well as colour (WCAG 1.4.1).
4. **Code looks like code.** Class names, SQL and settings are in a monospace font in code blocks with "Copy".
5. **One component per job.** One chip component with variants, one banner with four tones, one table; no look-alike duplicates (6.6).

### 6.2 Colour palette
Two modes, **Light** (default) and **Dark**, as modes of one set of variables (Figma collection "Color"; CSS custom
properties in the product) (D20). Tokens are named by role, not by hue, so a value can change without renaming, and
every component uses the tokens, so a screen changes mode without being redrawn. Light follows direction A (cool
neutral greys, blue accent `#3554F0`), Dark follows direction B (near-black blue-grey, sky-blue accent `#5CC8FF`
with dark text on primary buttons) of issue #79.

| Token | Light | Dark | Use |
|---|---|---|---|
| `color.bg.page` | `#F7F8FA` | `#0E1014` | Page background |
| `color.bg.surface` | `#FFFFFF` | `#15181E` | Cards, tables, panes, dialogs |
| `color.bg.subtle` | `#F1F3F6` | `#1C2028` | Code blocks, neutral chips, table header |
| `color.bg.sidebar` | `#F3F4F7` | `#111318` | Sidebar background |
| `color.border.default` | `#E4E7EC` | `#272C35` | Dividers, card and dialog edges (1 px, decorative) |
| `color.border.control` | `#7D8592` | `#6E7787` | Input, select and checkbox borders (must be visible) |
| `color.text.primary` | `#14171C` | `#ECEEF2` | Body text, titles, links (underlined), active navigation text |
| `color.text.secondary` | `#4A5260` | `#A6AEBB` | Secondary text, table headers, share-of-time bar |
| `color.text.muted` | `#646C79` | `#8D95A3` | Hints, captions, "before" values |
| `color.text.on-action` | `#FFFFFF` | `#0B0D10` | Text and icons on primary and danger buttons |
| `color.action.primary` | `#3554F0` | `#5CC8FF` | Primary button and focus ring only |
| `color.action.primary.hover` | `#2742CC` | `#8FD9FF` | Hover and pressed state of the primary button |
| `color.nav.active.bg` | `#E9ECF1` | `#232831` | Active sidebar item, selected table row, ghost button hover |
| `color.indicator` | `#14171C` | `#ECEEF2` | Selection and progress marks: active navigation bar, selected row edge, selected tab, checked box, progress fill |
| `color.overlay.scrim` | `#14171C` | `#000000` | Scrim behind dialogs (40% layer opacity) |
| `color.success.text` | `#0E6E3D` | `#5ED69C` | Improves, success messages |
| `color.success.bg` | `#EDF8F2` | `#10281D` | Success background |
| `color.success.strong` | `#15803D` | `#3CC983` | "After" marks in charts, success icons |
| `color.danger.text` | `#A8231A` | `#FF8F86` | Errors, Makes it worse |
| `color.danger.bg` | `#FEF1F0` | `#331718` | Danger background |
| `color.danger.strong` | `#C4291D` | `#FF6F64` | Danger button, error border and field error text |
| `color.warning.text` | `#844600` | `#F3C46D` | Inconclusive, warnings |
| `color.warning.bg` | `#FFF5E3` | `#2C2312` | Warning background |
| `color.info.text` | `#1849A9` | `#8FB6FF` | Info banners |
| `color.info.bg` | `#EEF4FF` | `#162139` | Info background |
| `color.neutral.text` | `#3F4652` | `#C5CBD5` | No meaningful effect, Not tested, Open |
| `color.neutral.bg` | `#F1F3F6` | `#232831` | Neutral chip background |
| `color.type.nplusone.text` | `#6526B8` | `#C9AEFF` | Chip "N+1" |
| `color.type.nplusone.bg` | `#F5EFFF` | `#251C3B` | Chip "N+1" background |
| `color.type.fullscan.text` | `#0B5A80` | `#7FD3F4` | Chip "Full table scan" |
| `color.type.fullscan.bg` | `#EAF5FB` | `#0F2832` | Chip "Full table scan" background |
| `color.type.connection.text` | `#B0186F` | `#FF8AC6` | Chips of connection problems (D30) |
| `color.type.connection.bg` | `#FDEEF6` | `#3A1A2C` | Chips of connection problems, background |

**Contrast ratios** (WCAG 2.2: 4.5:1 for normal text, 3:1 for large text and for borders, focus rings, selection
marks and chart marks). Computed with `tools/contrast.py` (relative luminance formula of WCAG); all pairs pass in
both modes:

**Light mode**

| Use | Foreground | Background | Ratio | Required | Result |
|---|---|---|---|---|---|
| Body text on surface | `#14171C` | `#FFFFFF` | 17.96:1 | 4.5:1 | pass |
| Body text on page background | `#14171C` | `#F7F8FA` | 16.90:1 | 4.5:1 | pass |
| Secondary text on surface | `#4A5260` | `#FFFFFF` | 7.87:1 | 4.5:1 | pass |
| Muted text (captions, hints) on surface | `#646C79` | `#FFFFFF` | 5.30:1 | 4.5:1 | pass |
| Muted text on page background | `#646C79` | `#F7F8FA` | 4.99:1 | 4.5:1 | pass |
| Secondary text on sidebar | `#4A5260` | `#F3F4F7` | 7.16:1 | 4.5:1 | pass |
| Active navigation item text | `#14171C` | `#E9ECF1` | 15.17:1 | 4.5:1 | pass |
| Text on primary button | `#FFFFFF` | `#3554F0` | 5.71:1 | 4.5:1 | pass |
| Text on primary button, hover | `#FFFFFF` | `#2742CC` | 7.67:1 | 4.5:1 | pass |
| Text on danger button | `#FFFFFF` | `#C4291D` | 5.70:1 | 4.5:1 | pass |
| Success text on success background | `#0E6E3D` | `#EDF8F2` | 5.82:1 | 4.5:1 | pass |
| Danger text on danger background | `#A8231A` | `#FEF1F0` | 6.52:1 | 4.5:1 | pass |
| Warning text on warning background | `#844600` | `#FFF5E3` | 6.80:1 | 4.5:1 | pass |
| Info text on info background | `#1849A9` | `#EEF4FF` | 7.42:1 | 4.5:1 | pass |
| Neutral chip text on neutral background | `#3F4652` | `#F1F3F6` | 8.55:1 | 4.5:1 | pass |
| N+1 chip text | `#6526B8` | `#F5EFFF` | 7.40:1 | 4.5:1 | pass |
| Full table scan chip text | `#0B5A80` | `#EAF5FB` | 6.80:1 | 4.5:1 | pass |
| Connection chip text | `#B0186F` | `#FDEEF6` | 5.84:1 | 4.5:1 | pass |
| Error text under a field | `#C4291D` | `#FFFFFF` | 5.70:1 | 4.5:1 | pass |
| Code text on code background | `#14171C` | `#F1F3F6` | 16.16:1 | 4.5:1 | pass |
| Input border on surface (non-text) | `#7D8592` | `#FFFFFF` | 3.72:1 | 3.0:1 | pass |
| Input border, error (non-text) | `#C4291D` | `#FFFFFF` | 5.70:1 | 3.0:1 | pass |
| Focus ring on surface (non-text) | `#3554F0` | `#FFFFFF` | 5.71:1 | 3.0:1 | pass |
| Focus ring on page background (non-text) | `#3554F0` | `#F7F8FA` | 5.37:1 | 3.0:1 | pass |
| Focus ring on sidebar (non-text) | `#3554F0` | `#F3F4F7` | 5.19:1 | 3.0:1 | pass |
| Selection mark on surface (non-text) | `#14171C` | `#FFFFFF` | 17.96:1 | 3.0:1 | pass |
| Chart mark, before (non-text) | `#7D8592` | `#FFFFFF` | 3.72:1 | 3.0:1 | pass |
| Chart mark, after (non-text) | `#15803D` | `#FFFFFF` | 5.02:1 | 3.0:1 | pass |

**Dark mode**

| Use | Foreground | Background | Ratio | Required | Result |
|---|---|---|---|---|---|
| Body text on surface | `#ECEEF2` | `#15181E` | 15.30:1 | 4.5:1 | pass |
| Body text on page background | `#ECEEF2` | `#0E1014` | 16.39:1 | 4.5:1 | pass |
| Secondary text on surface | `#A6AEBB` | `#15181E` | 7.95:1 | 4.5:1 | pass |
| Muted text (captions, hints) on surface | `#8D95A3` | `#15181E` | 5.89:1 | 4.5:1 | pass |
| Muted text on page background | `#8D95A3` | `#0E1014` | 6.31:1 | 4.5:1 | pass |
| Secondary text on sidebar | `#A6AEBB` | `#111318` | 8.31:1 | 4.5:1 | pass |
| Active navigation item text | `#ECEEF2` | `#232831` | 12.74:1 | 4.5:1 | pass |
| Text on primary button | `#0B0D10` | `#5CC8FF` | 10.34:1 | 4.5:1 | pass |
| Text on primary button, hover | `#0B0D10` | `#8FD9FF` | 12.54:1 | 4.5:1 | pass |
| Text on danger button | `#0B0D10` | `#FF6F64` | 7.14:1 | 4.5:1 | pass |
| Success text on success background | `#5ED69C` | `#10281D` | 8.62:1 | 4.5:1 | pass |
| Danger text on danger background | `#FF8F86` | `#331718` | 7.46:1 | 4.5:1 | pass |
| Warning text on warning background | `#F3C46D` | `#2C2312` | 9.53:1 | 4.5:1 | pass |
| Info text on info background | `#8FB6FF` | `#162139` | 7.86:1 | 4.5:1 | pass |
| Neutral chip text on neutral background | `#C5CBD5` | `#232831` | 9.07:1 | 4.5:1 | pass |
| N+1 chip text | `#C9AEFF` | `#251C3B` | 8.40:1 | 4.5:1 | pass |
| Full table scan chip text | `#7FD3F4` | `#0F2832` | 9.14:1 | 4.5:1 | pass |
| Connection chip text | `#FF8AC6` | `#3A1A2C` | 7.11:1 | 4.5:1 | pass |
| Error text under a field | `#FF6F64` | `#15181E` | 6.53:1 | 4.5:1 | pass |
| Code text on code background | `#ECEEF2` | `#1C2028` | 14.05:1 | 4.5:1 | pass |
| Input border on surface (non-text) | `#6E7787` | `#15181E` | 3.94:1 | 3.0:1 | pass |
| Input border, error (non-text) | `#FF6F64` | `#15181E` | 6.53:1 | 3.0:1 | pass |
| Focus ring on surface (non-text) | `#5CC8FF` | `#15181E` | 9.45:1 | 3.0:1 | pass |
| Focus ring on page background (non-text) | `#5CC8FF` | `#0E1014` | 10.12:1 | 3.0:1 | pass |
| Focus ring on sidebar (non-text) | `#5CC8FF` | `#111318` | 9.88:1 | 3.0:1 | pass |
| Selection mark on surface (non-text) | `#ECEEF2` | `#15181E` | 15.30:1 | 3.0:1 | pass |
| Chart mark, before (non-text) | `#6E7787` | `#15181E` | 3.94:1 | 3.0:1 | pass |
| Chart mark, after (non-text) | `#3CC983` | `#15181E` | 8.36:1 | 3.0:1 | pass |

Pairs that are **not allowed**: `color.border.default` (1.24:1 on white in Light) is never the only edge of a
control. Muted text on `color.bg.subtle` now passes (4.77:1 Light, 5.41:1 Dark), so hints may sit on grey.

Blue accent and status colours: the accent is reserved for the primary action and focus, so it does not compete
with the status colours; info banners use their own darker blue text on a tinted background and always carry the
info icon and a title.

![Foundations in Figma](figma/foundations.png)

*Figure 6.1. Figma page 01 Foundations: colour variables in Light and Dark mode with contrast pairs, type scale, grid, spacing, radius. [Figma page](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=2-23).*

![Dark mode](figma/screens/dark/SCR-05%20Problems%20-%20Dark%20-%20Problem%20selected.png)

*Figure 6.2. SCR-05 Problems in Dark mode: the same frame with the Color variables set to Dark. [Figma frame](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=54-11932).*

### 6.3 Typography
Fonts: **Geist** for the interface and **Geist Mono** for code, both under the SIL Open Font License
(permissive, ADR 0007), self-hosted (no requests to external font services). Fallbacks: `system-ui, sans-serif`
and `ui-monospace, monospace`. The same fonts and sizes are used in both modes (D20). Font family and style are
variables (Figma collection "Typography": `font.sans`, `font.mono`, `font.style.*`) that the text styles use, so the
family can change in one place.

| Token | Size / line height | Weight | Use |
|---|---|---|---|
| `type.display` | 22 / 28 px | 600 | Page title (one per page, `h1`) |
| `type.title` | 16 / 24 px | 600 | Card, pane and section titles (`h2`) |
| `type.subtitle` | 14 / 20 px | 600 | Sub-sections, dialog titles (`h3`) |
| `type.metric` | 18 / 24 px | 600 | Numbers in metric rows and key numbers (tabular figures) |
| `type.body` | 13 / 20 px | 400 | Body text, table cells, inputs |
| `type.body.strong` | 13 / 20 px | 500 | Labels, row titles, buttons |
| `type.caption` | 12 / 16 px | 400 | Hints, chart axes, chips (minimum size) |
| `type.code` | 12 / 18 px | 400 | Code blocks, place in code, SQL |

Why 13 px body: the workbench layout shows a table and a detail pane side by side, and developer tools (IDEs, code
hosting, database clients) use 12-13 px for dense data; nothing is smaller than 12 px, line height is at least
18 px, and text can be zoomed to 200% without loss (section 12). Numbers use tabular figures so columns align.

### 6.4 Grid, spacing, shape
| Item | Value |
|---|---|
| Design frame | 1440 x 900 |
| Adaptive layout (D23, ADR 0014, [`docs/adaptive-ui/`](../adaptive-ui/README.md)) | watch < 320 px (icon row, read-only, I-11); mobile 320-599 (4 columns, top bar + bottom tabs, one pane); tablet 600-1023 (8 columns, side rail, one pane; two on an unfolded foldable); desktop 1024-1919 (12 columns, sidebar, list + detail); large ≥ 1920 (content ≤ 1760 px); ultrawide 21:9 (three panes). Source: Figma collection "Breakpoint", `qopt-web/src/shared/config/breakpoints.json`. 400 % zoom reflows to one column (WCAG 1.4.10) |
| Layout | sidebar 200 px; 12 columns, 16 px gutters, 24 px side padding; Problems detail pane 368 px; result summary column 340 px |
| Spacing (8 px base) | 4, 8, 12, 16, 24, 32, 48; in a group 8, between groups 16, sections 24 |
| Radius, edges | 6 px controls and chips, 8 px cards, panes, dialogs; 1 px border `color.border.default`; shadow only on dialogs, toasts, menus, always with a border |
| Icons | Lucide (ISC), 16 px in text, 20 px in buttons, stroke 1.5; always with a label or accessible name |
| Target size | touch ≥ 44 x 44 px (D23); mouse: buttons 32 px (40 on sign-in and dialog actions), icon buttons ≥ 32 x 32, checkbox hit area 24 x 24 (WCAG 2.5.8) |

### 6.5 Components and states
Every interactive component has the states **default, hover, focus-visible, pressed, disabled**; where relevant
also **loading, error, selected**. Focus-visible is always a 2 px `color.action.primary` ring with a 2 px gap,
never removed.

| Component | Variants | States and rules | Used on |
|---|---|---|---|
| App shell: Sidebar | active item = each of 5 sections; collapsed | Active: bar + background + bold, `aria-current="page"` | All signed-in |
| Project switcher | - | Opens a list with search; Esc closes; shows current project name | All signed-in |
| Page header | with or without breadcrumbs and main action | One `h1` | All |
| Button | primary, secondary, danger, ghost (text) | + loading (spinner, label kept, disabled); one primary per area | All |
| Icon button | - | Accessible name required; tooltip repeats the name | Copy, close |
| Text field | text, e-mail, password (show/hide) | + error (red border + icon + message), read-only | SCR-01, 03, 13 |
| Number field with steppers | - | Steppers are buttons with names "Fewer runs", "More runs"; min and max announced | SCR-07 |
| Select | single | + error; options from data only | SCR-07, filters |
| Text area with counter | - | Counter turns red above the limit; message V-11 | SCR-09 dialogs |
| Checkbox group | - | Group label; error V-14 | SCR-13 |
| Filter bar | dropdown filters + "Clear filters" | Value shown in the control ("Type: All") | Lists |
| Tabs | - | Arrow keys move between tabs; URL changes | Project settings, Administration |
| Table | sortable header, clickable rows | Row hover and focus; sort state announced; skeleton rows | Lists |
| Chip | problem type (N+1, Full table scan), suggestion status (Not tested, Tested, Accepted, Rejected), verdict (Improves, No meaningful effect, Makes it worse, Inconclusive), verification status (Queued, Running, Finished, Failed, Not started, Cancelled) | Text + icon/colour; never colour only | Lists, details |
| Code block | plain, diff (+ / - lines with sign and colour) | "Copy" button; horizontal scroll, no wrapping of code | SCR-03, 04, 06, 07 |
| Metric row | before -> after; single value | Label left, "after" value right in `type.metric`, "before" muted after it ("from 14.2 ms"); units always written | SCR-09 |
| Detail pane | with header actions "Ask AI" and "Close details" | Opens next to the list; focus moves to the pane title; Esc closes it and returns focus to the row; `aria-label` names the problem | SCR-05 |
| Charts | bars to the median with run dots | Text alternative or table; marks 3:1 contrast; no information by colour only (rows named Before and After) | SCR-09 |
| Progress | step list; progress bar | Current step has icon + "In progress" text; `aria-live="polite"` on step change | SCR-08 |
| Banner | info, success, warning, error | Icon + title + text + optional action; errors use `role="alert"` | All |
| Toast | success, error | 6 s, pauses on hover and focus, can be closed, never the only place of an error | Copy, decisions |
| Dialog | confirm, form | Focus moves in and returns to the trigger; Esc = Cancel; danger action on the right, never focused by default | SCR-03, 08, 09, 13 |
| Empty state | with and without action | Reason + one action | Lists |
| Skeleton | row, card | Shown after 300 ms | Lists, details |
| Example-data tag | - | "Example values, not measurements" (Figma and PDF only, never in the product) | Figma screens |

![Component library](figma/components.png)

*Figure 6.3. Figma page 02 Components: every component of 6.5 with its variants and states. [Figma page](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=2-24).*

### 6.6 No duplication
- One **Chip** component with a `kind` property (type, status, verdict, verification) instead of four components.
- One **Banner** with a `tone` property; toasts reuse the same icons and colours.
- Buttons: four variants only; there is no separate "link button" style.
- Names in the interface are the same everywhere (glossary in section 1); "Suggestion" is never called "Recommendation" on screen.

### 6.7 Motion
Motion is used only to show what changed after a user action or a status change; nothing moves for decoration and
nothing moves by itself except the spinner of a running action (D22). The same durations and curves are used in the
Figma prototype (page 06, Smart Animate) and in the application (CSS variables in `tokens.css`).

| Token | Value | Figma prototype |
|---|---|---|
| `--motion-duration-fast` | 120 ms | Button and icon button: hover and press (variant change) |
| `--motion-duration-dialog` | 180 ms | Dialogs and the overlay behind them |
| `--motion-duration-base` | 200 ms | Detail pane, messages, verdict, SCR-08 steps, expand and collapse |
| `--motion-ease-out` | `cubic-bezier(0, 0, 0.58, 1)` | Ease out |
| `--motion-ease-in-out` | `cubic-bezier(0.42, 0, 0.58, 1)` | Ease in and out |
| `--motion-distance` | 16 px | Slide of the detail pane |
| `--motion-distance-small` | 8 px | Slide of messages |
| `--motion-scale-from` | 0.96 | Start size of a dialog |

| Where | Motion | Duration and curve |
|---|---|---|
| Detail pane on SCR-05 | Slides in from the right by 16 px and fades in when it opens; no motion when a filter or the next problem replaces it | base, ease out |
| Dialogs (C-01 to C-05, accept, reject, add) | Dialog fades in and grows from 96 %; the overlay fades in; the reverse on close | dialog, ease out |
| Toasts (S-01 to S-05, ERR-04) | Fade in and rise by 8 px | base, ease out |
| Banners with `role="alert"` or `"status"`, field errors | Fade in and drop by 8 px | base, ease out |
| SCR-08 progress card | Cross-fade to the next state at each 5 s refresh (view transition when the new state is shown) | base, ease in and out |
| Answer block on SCR-09 | Fades in when the result loads | base, ease out |
| "Measured runs", "Show JSON", "Show execution plan" | Smooth expand and collapse where the browser supports `::details-content`; elsewhere they open at once | base, ease in and out |
| Buttons and icon buttons | Colour change on hover; press moves the button down by 1 px | fast, ease out |

**Not animated:** charts, numbers (metrics, key numbers, counters, share of time), table rows, page changes, the
progress bar and the skeleton (it appears after 300 ms without a fade, section 7).

**Reduce motion.** When the operating system asks for reduced motion (`prefers-reduced-motion: reduce`), every
duration token is 0 ms, distances are 0 and the scale is 1, so content appears at once; a global rule also stops
animations that do not use the tokens (the spinner stops turning, its icon stays). The check is the Playwright test
"motion stops when the system asks for reduced motion" in `qopt-web/e2e/accessibility.spec.ts` (checklist row 23).
Nothing flashes in any mode (WCAG 2.3.1).

## 7. Exception handling: loading, empty, errors
| Situation | Behaviour | Why |
|---|---|---|
| Page or table loading | Skeleton after 300 ms (no flash for fast responses); layout does not jump | Perceived speed; no layout shift for screen magnifier users |
| Action in progress | Button spinner, button disabled, label kept | Prevents double submit (two projects, two verifications) |
| Empty list | Reason + one next action (E-01 to E-08) | An empty table without explanation looks like an error |
| Validation error | Under the field, on leaving the field and on submit; summary banner on submit with links to fields | Errors are found where they are fixed (WCAG 3.3.1, 3.3.3) |
| Server error on load | ERR-11 in place of the table + "Try again"; filters kept | The user does not lose context |
| Server error on submit | Error banner; all input kept | Nothing typed is lost (WCAG 3.3.7 redundant entry) |
| Network lost | ERR-13 banner; polling continues; buttons that need the server show the banner again on click | Long verifications must survive short outages |
| Session expired | Redirect to SCR-01 with I-02, then back to the same page and filters | Users do not need to find their place again |
| No permission | Hidden or disabled with reason (3.3); direct request -> SCR-14 ERR-17 | Prevention first, clear message second |
| Long operation | SCR-08: steps, time left, leave and return, cancel | NFR2 |

## 8. Figma file and interactive prototype
The screens are produced from this specification in a **new** Figma file named **"Query Optimizer UX"** (the file
`Vimh7iafmGz68qtNv89SKx` keeps the BA-block mockups of Appendix B.5 unchanged).

| Page | Content |
|---|---|
| 00 Cover and index | Title, how to read, links to every page and to this document; legend of IDs |
| 01 Foundations | Colour tokens (as variables) with contrast notes, typography styles, grid, spacing, radius, icons |
| 02 Components | Every component of 6.5 with all variants and states, as Figma components with properties |
| 03 Scenarios | SC1-SC3 flows (from `diagrams/`), each step linked to its screen frame |
| 04 Navigation | Sitemap with roles and states, linked to frames |
| 05 Screens | SCR-01 to SCR-14 frames named "SCR-05 Problems / Filled", "SCR-05 Problems / Empty filters", ... |
| 06 Prototype | Clickable flows "SC1 Connect", "SC2 Verify", "SC3 Decide", including error and alternative branches |
| 07 Accessibility | Focus order annotations, landmarks, headings, target sizes, the checklist of section 12 |
| 08 Adaptive layouts | Mobile 390, Tablet 834 and Desktop 1440 variants of SCR-04, SCR-05, SCR-06, SCR-09 (result and decision); landscape, 4K, ultrawide, foldable and watch frames; keyboard-open form; SCR-16 Display settings; Light and Dark (D23) |
| 09 Adaptive components | Navigation (bottom tab bar, side rail, top bar), sticky action bar, row card; buttons, icon buttons and fields in sizes Mobile, Tablet, Desktop with every state; touch targets 44 px |

**Links.** File: https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=0-1. Prototype start points (page 06): [SC1 Connect](https://www.figma.com/proto/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=64-3&starting-point-node-id=64%3A3), [SC2 Verify](https://www.figma.com/proto/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=64-240&starting-point-node-id=64%3A240), [SC3 Decide](https://www.figma.com/proto/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=64-570&starting-point-node-id=64%3A570). Pages: [03 Scenarios](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=2-25), [04 Navigation](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=2-26), [06 Prototype](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=2-28).

| Prototype rule | |
|---|---|
| Transitions | Smart Animate with the motion tokens of 6.7; page changes dissolve in 200 ms |
| Frame names | start with the screen ID, as in the PDF and the diagrams |
| Comments | each frame: scenario step, stories, the "why" of its main decision |
| Error branches | hotspots named in the frame's annotation (e.g. "click the Password label to see ERR-01") |

![Scenarios page](figma/scenarios.png)

*Figure 8.1. Figma page 03 Scenarios: SC1-SC3 with branches, each step linked to its frame. [Figma page](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=2-25).*

![Navigation page](figma/navigation.png)

*Figure 8.2. Figma page 04 Navigation: sitemap linked to frames, page states and role matrix. [Figma page](https://www.figma.com/design/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=2-26).*

## 9. Usability testing

> **Status: plan ready, sessions not run yet.** The results tables below are an empty template. They must be filled
> only with data from real sessions run by the author. No result in this section may be estimated or invented.
> Session kit (moderator script, task cards, consent, SUS form) and results workbook:
> [`usability/`](usability/session-kit.md).

### 9.1 Goals
1. Check that developers find the code behind the most expensive query without help (NFR7, KPI4).
2. Check that users read the verdict and its certainty correctly and do not mistake "Tested" for "Improves" (KPI3).
3. Find problems in starting a verification and in the decision step, and fix them in the prototype before implementation of the remaining screens.
4. Measure overall usability with the System Usability Scale (SUS) [19] (NFR7 target: at least 68).

### 9.2 Hypotheses
| ID | Hypothesis | Success criterion |
|---|---|---|
| H1 | Developers find the class and method behind the most expensive problem of an endpoint without help | At least 4 of 5 participants complete T2 without help |
| H2 | Users interpret the verdict and its certainty correctly | At least 4 of 5 give the correct answer to both T4 questions |
| H3 | Starting a verification needs no help | At least 4 of 5 complete T3 without a validation error left unresolved; median time under 2 minutes |
| H4 | Tech leads understand why a non-improving fix cannot be accepted (since D28: added to the plan) | Participant explains the reason in their own words (T5) |
| H5 | Overall usability is acceptable | Mean SUS at least 68 |

### 9.3 Participants
| Item | Rule |
|---|---|
| Who | ≥ 5 backend developers (Java/Spring ≥ 2 years), ≥ 1 tech lead or senior for T5; platform designers excluded |
| Recruitment | colleagues and developers from the requirements conversations, with their agreement |
| Recorded | role, years of experience, the measures below; no names; recordings only with permission, kept in `private/` |

### 9.4 Method and setup
| Item | Rule |
|---|---|
| Format | moderated, about 40 min, in person or video, think-aloud |
| Object | Figma prototype (page 06) or the running platform with PetClinic data |
| Help | moderator helps only after 2 min stuck or when asked; counts as "with help" |
| Order | consent → background → T1-T5 → SUS → interview ("What was hardest? What would you change?") |

### 9.5 Tasks
| ID | Scenario | Task given to the participant | Success when | Measures |
|---|---|---|---|---|
| T1 | SC1 | "Your team wants to connect the service Spring PetClinic. Register it and find the settings you would give to the application." | Key copied and the 4 settings located | Success, time, errors, help |
| T2 | SC2.1-2.2 | "Users say the owners search page is slow. Find the code that causes most of the database time." | Names `OwnerController.processFindForm()` and the `Pet.visits` mapping | Success, time, errors, help (H1) |
| T3 | SC2.3-2.4 | "Test whether loading visits in batches helps. Use 20 runs." | Verification started with 20 runs | Success, time, validation errors (H3) |
| T4 | SC2.5 | "Does the change help? How sure is the result?" (on an "Improves" result, then on an "Inconclusive" result) | Correct reading of verdict and certainty for both | Correct answers (H2) |
| T5 | SC3 | "As tech lead, decide on the two tested suggestions." (one Improves, one Makes it worse) | Accepts the first; rejects the second with a reason; explains why the second cannot be accepted (since D28: "Add to plan" is disabled) | Success, time, errors (H4) |

### 9.6 Metrics and how they are recorded
| Metric | How |
|---|---|
| Success rate | per task: full (no help), partial (help or wrong detail), fail |
| Time on task | end of reading → declared end, seconds; median and range |
| Errors | wrong navigation undone, validation messages shown, wrong answers |
| Help count | moderator hints |
| SUS | 0-100 per participant, mean |
| Problems | task, screen ID, participants affected, severity 4 blocks / 3 major / 2 minor / 1 cosmetic; priority = severity x participants; severity 4 or ≥ 3 participants first |

### 9.7 Results template (to be filled after the sessions)
Participants:

| P | Role | Years of experience | Date | Format | Prototype or platform |
|---|---|---|---|---|---|
| P1 | _to be filled_ | | | | |
| P2 | | | | | |
| P3 | | | | | |
| P4 | | | | | |
| P5 | | | | | |

Task results (S = full / P = partial / F = fail; time in seconds; E = errors; H = hints):

| Task | P1 | P2 | P3 | P4 | P5 | Success rate | Median time | Total errors |
|---|---|---|---|---|---|---|---|---|
| T1 | | | | | | | | |
| T2 | | | | | | | | |
| T3 | | | | | | | | |
| T4 | | | | | | | | |
| T5 | | | | | | | | |

SUS: P1 __, P2 __, P3 __, P4 __, P5 __; mean __.

Hypotheses: H1 __ (supported / not supported), H2 __, H3 __, H4 __, H5 __.

Problems found and changes made:

| ID | Problem | Task, screen | Participants affected | Severity | Priority | Change to the prototype | Re-checked |
|---|---|---|---|---|---|---|---|
| UP-1 | _to be filled_ | | | | | | |

## 10. Decision log
| ID | Decision | Why | Alternatives considered |
|---|---|---|---|
| D1 | Single-page application in React, TypeScript and Vite, talking to the platform only through the JSON API of `docs/api/openapi.yaml` (ADR 0011, superseding the server-rendered pages of ADR 0007) | The university Front-end criterion asks for a single-page application with client-side routing, client state, a typed API layer and component tests; exactly one interface is kept, so usability sessions test what is shipped; until the platform implements the API, the client runs against a mock server built from the same contract | Keep the server-rendered pages of ADR 0007 (cannot meet the criterion); an SPA next to the server-rendered pages (two interfaces drift) |
| D2 | Layout: sidebar + list + detail; on Problems the detail opens as a pane next to the list (amended by D19) | Pattern known from analogs and developer tools (IN7); every section one click away | Top menu (less room for 5 sections and a project switcher); dashboard home (adds a step before the problems) |
| D3 | Home of a project is the Problems list sorted by share of time | The main trigger is "something is slow" (SC2); the most expensive problem is first (US2.4) | Overview dashboard with charts (one more click, no task starts there) |
| D4 | Status `VERIFIED` is shown as "Tested" + verdict chip; only "Improves" looks positive | A "Verified" label next to "Makes it worse" would read as approval (KPI3, IN3) | Show "Verified" (misleading) |
| D5 | Verdict names in plain words: Improves, No meaningful effect, Makes it worse, Inconclusive | Same as the BA document; no statistics terms on the first level; details on demand | Technical names (Neutral, Degrades) |
| D6 | Share of time as bar + number; statuses as text + icon + colour | Order at a glance and exact value; information never by colour alone (WCAG 1.4.1) | Colour-only heat map |
| D7 | Place in code shown in the list, call path in details | Answers the most time-consuming step directly (IN1, KPI4) | Code only in details (one more click for every problem) |
| D8 | Verify form has three inputs; other conditions fixed and shown on the result | Comparable results; fewer mistakes; ADR 0005 defines the conditions | Full settings form (more errors, results not comparable) |
| D9 | A fix whose test showed no gain cannot be added to the plan (disabled with reason; until D28 this was the rule of "Accept"); since D30 a fix without a test may go into the code, marked "Not tested" | Prevents harmful or uncertain changes (KPI3); teaches the rule | Allow any fix |
| D10 | Hide actions a role can never do; disable with reason actions blocked by state | Short screens; users learn rules that can change | Disable everything (cluttered) or hide everything (confusing) |
| D11 | Short tasks in dialogs (register project, decisions, cancel) | User stays in context; one field or one confirmation | Separate pages (more navigation) |
| D12 | No self-service password reset; "Ask your administrator" | Users are created by an administrator inside the organization; no e-mail service in scope | Reset by e-mail (needs e-mail delivery, out of scope) |
| D13 | (Superseded by D23) Desktop first (from 1280 px, reflow at zoom); light theme only (theme part superseded by D20) | Developer tool used at a desk; effort goes to accessibility of one theme | Dark theme (later), mobile layout (out of scope, BA 2.3) |
| D14 | Rejection needs a reason, acceptance note is optional | A rejected suggestion without a reason will be raised again; acceptance is explained by the evidence | Reason for both (slower, low value) |
| D15 | Verification progress can be left, cancelled and is polled every 5 s | Verification takes minutes (NFR2); 5 s is the same refresh as live metrics (US6.1) | Blocking page (users wait), push updates (more infrastructure) |
| D16 | AI assistant invisible when off; output labelled "Generated, not tested" | Off by default (US3.4, BA 2.8); generated text must not look like evidence | Disabled teaser button (noise) |
| D17 | WCAG 2.2 AA as the checklist basis | NFR7 names WCAG 2.1 AA; 2.2 includes 2.1 and adds focus and target-size rules relevant to tables and dialogs | WCAG 2.1 only |
| D18 | Values shown as `?` and the privacy line on the connection screen | Users trust the tool more if privacy is visible when data first arrive (IN6) | Mention only in documentation |
| D19 | Visual direction "Workbench" (owner's choice, 23 Nov 2026): dense layout, Geist 13 px, teal accent, 200 px sidebar, detail pane on Problems, summary and decision column on the verification result (accent colour and theme superseded by D20) | Developer tools are dense and the main persona works on a desktop screen; the pane removes the page change between a problem and its fixes; the summary column keeps the verdict, the numbers and the decision visible together (principle "Evidence first") | Four other directions drawn on SCR-05 and SCR-09: the specification as first written (Inter, blue, cards), a ruled "measurement record" without cards, a full-width verdict banner, and a top navigation bar (rejected by D2) |
| D20 | Modern developer-tool style with Light and Dark modes (owner's choice, 23 Nov 2026, issue #79): direction A as Light, direction B as Dark; one blue accent only for the primary action and focus; neutral selection marks (`color.indicator`); 1 px borders instead of shadows; radius 6/8 px; same fonts (Geist, Geist Mono) and sizes in both modes | The Workbench style looked dated next to current developer tools; the teal accent was used for many non-action elements and sat close to the green verdict; developers often work in dark editors, so a dark mode lowers glare without changing the screens; keeping the accent for actions only makes the verdict and status colours the only colour on result screens (principle 2) | Direction C "Ink" (monochrome, IBM Plex), direction B with Inter in both modes, and keeping the teal Workbench palette; fonts per mode rejected because the two modes would read as two products |
| D21 | Suggestion kinds are named as in the glossary everywhere: "Add index", "Fix repeated queries", "Rewrite query" (owner's choice, 23 Nov 2026, issue #55) | The names say what the fix does and read as actions; "Fix repeated queries" points back to the problem type "Repeated queries (N+1)"; the built pages, filters and the glossary already used them | Chip labels by where the change is made ("ORM change", "Query change"), which left "Add index" without a matching name |
| D22 | Minimal, functional motion (owner's request, 24 Nov 2026): 100-200 ms transitions only where something changes after an action or a status change (detail pane, dialogs, messages, SCR-08 steps, verdict, expand and collapse, button feedback); one set of tokens for Figma and CSS; all motion off with "reduce motion" (6.7) | The product is a tool for reading measurements: motion must not delay reading, suggest a trend in numbers or draw attention away from the verdict (principle "Evidence first"); short entrances show where new content appeared, which helps screen magnifier users find it; fixed tokens keep the prototype and the build alike; vestibular disorders make "reduce motion" a hard requirement (WCAG 2.3.3, adopted in row 23) | No motion at all (state changes such as a pane opening or a toast appearing are easy to miss); richer motion with animated charts, counting numbers and page transitions (slower to read, numbers in motion look like live data, more to test) |
| D23 | Adaptive layout for every device class (owner's brief for the Adaptive UI criterion, 24 Nov 2026; ADR 0014): shared breakpoints, bottom tab bar on phones, side rail on tablets, sidebar on desktop; 1, 2 or 3 panes; 44 px touch targets; SCR-16 Display settings. Supersedes D13 | The platform is also checked away from the desk (a running verification, a decision); one interface for every screen keeps the specification and the build in line | Desktop only with reflow (D13); a separate mobile application (two interfaces) |
| D24 | First-visit tour over the real interface (owner's request, 21 Dec 2026; ADR 0057): highlights each section and ends with how to connect a project; once per user and browser, reopened from the account menu | New users did not know what the five sections hold and did not find the connection steps under "Project settings"; pointing at the real element works on every navigation pattern | A welcome page with text (does not show where things are); a third-party tour library (one more dependency, its own focus handling and styles) |
| D25 | Verification result in one column: the fix, one large answer, the decision, evidence in tabs (owner's choice of three mockups, 22 Dec 2026; ADR 0069) | The verdict was told three times (tiles and two charts) while the fix and the next step were hard to find | Same two columns with one chart; before and after side by side with the plan |
| D26 | A selected problem fills the window beside a short list; the headline says in words what happens; one number per problem; SQL and totals closed; the assistant opens with "Ask AI" (owner's choice of two mockups, 25 Dec 2026; ADR 0081) | The owner could not read the 368 px pane: "446 calls", "100% of time" and "48 max" had no meaning on their own | Separate page per problem: no list beside it |
| D27 | Everything above the problems in one row; Endpoint, Type and Period behind "Filters" beside the search (owner's request, 28 Dec 2026; ADR 0100) | Title, status and filters took three rows before the data, and "Filters" stood alone in the far corner | Filters always visible in a row of their own |
| D28 | One path: a problem has fixes, a fix has tests, the plan holds the chosen fixes; one pair "Add to plan" and "Reject" under the fix; tabs To do, In plan, Fixed, Rejected; Suggestions and Verifications left the menu (owner's request after two usability sessions, 28 Dec 2026; ADR 0107) | Testers did not know what to press next: a fix was tested, accepted, planned and checked on five pages | Keep Accept as a step of the tech lead (a second yes to the same question) |
| D29 | Project settings as one page with four rows that show their state and open in place; one Account page; the next thing to do on Projects, Live and Versions (owner's request, 28 Dec 2026; ADR 0109) | Settings did not say what was missing; six pages for what two can hold | Tabs with states |
| D30 | "Too many queries per request" is a group of its problems; one colour per family of types; a test is advised, not required; one list in the Fix plan; Fixed is a page; buttons next to their text (owner's feedback on the live site, 28 Dec 2026; ADR 0110) | Problems inside a problem were counted twice; without a database copy a planned fix could not be used; "2 fixes work live" stood next to "Fixed 1" | The test as a condition; a tab "Fixed" beside the page |
| D31 | Problems stand under their endpoint; two buttons to change the code; "No effect yet", "Can't be tested" and "Share of SQL time" explain themselves; Live shows when requests ran (usability sessions P3, P4, ADR 0111) | Both participants asked what the numbers and states mean and what to do next | More text on the page instead of "i" |

### Open decisions (owner)
| ID | Question | Proposal |
|---|---|---|
| O1 | Cancelling a verification needs a status; `verification_status` has no `CANCELLED` | Add `CANCELLED` (inactive, with reason) in a new migration; until then hide "Cancel" |
| O2 | Should the database also forbid `ACCEPTED` when the latest verdict is not `IMPROVES`? | Yes, by extending the status trigger; the interface already prevents it |
| O3 | How does a `pg_dump` file reach the platform: browser upload or a path on the platform server? | Decided (owner, 23 Nov 2026, issue #62): path in a configured folder on the platform server (ADR 0010); upload later |
| O4 | Sign-in page with a session instead of HTTP Basic (ADR 0007 MVP) | Form sign-in with users of `docs/database` (#44); decided: ADR 0009 (accepted 2026-11-23) |
| O5 | Upper limit of runs per variant | 50 (keeps a verification within the NFR2 time budget on the reference machine; to be checked) |
| O6 | DevOps engineer has no own role in the database | Every role registers projects (ADR 0073); add a role only if the pilot needs it |

## 11. Traceability
| Story | Scenario steps | Screens | Messages |
|---|---|---|---|
| US1.1 | SC1.5-SC1.7 | SCR-04 | I-04, S-03 |
| US1.2 | SC2.1, SC2.2 | SCR-05, SCR-06 | - |
| US1.4 | SC1.7 | SCR-04, SCR-06 | S-03 |
| US2.1 | SC2.2 | SCR-06 | - |
| US2.2 | SC2.1 | SCR-05, SCR-06 | I-03 |
| US2.4 | SC2.1 | SCR-05 | - |
| US3.1, US3.2 | SC2.2 | SCR-06 | I-05 |
| US3.4 | - | SCR-06 (only if turned on) | - |
| US4.1 | SC2.3, SC2.4 | SCR-07, SCR-08 | V-07 to V-09, ERR-05 to ERR-08, ERR-10, ERR-12, C-03, I-07 |
| US4.2 | SC2.5, SC3.2 | SCR-09 | verdict texts |
| US5.1 | SC2.1 | SCR-05 | E-03 to E-05, ERR-11 |
| US5.2 | SC3.1-SC3.4 | SCR-06, SCR-09 | V-11, V-23, S-11 |
| US5.3 | SC3.3 | SCR-09 (details) | - |
| US6.1 | - | SCR-15 | - |
| US5.5 | - | SCR-19, SCR-20, SCR-22 | S-12, E-10 |
| US7.1 | SC1.2-SC1.4 | SCR-02, SCR-03, SCR-04 | V-04, V-05, ERR-03, ERR-04, C-01, C-02, S-01 |
| US7.2 | SC3-E3 | SCR-01, SCR-13, SCR-14 | V-01 to V-03, V-13 to V-15, ERR-01, ERR-02, ERR-16, ERR-17, C-05, I-09 |

## 12. Accessibility checklist (WCAG 2.2 AA)
Basis: WCAG 2.2 level AA, success criteria relevant to this interface; numbers in brackets. "Design" items are
checked in Figma, "Build" items in the implementation (automated check plus manual keyboard and screen reader
pass on SCR-05, SCR-07, SCR-09 and SCR-01).

| # | Check | WCAG | Where it is handled | Design | Build |
|---|---|---|---|---|---|
| 1 | Text contrast at least 4.5:1 (3:1 for 18.66 px bold or 24 px and larger) | 1.4.3 | Section 6.2, `tools/contrast.py` | [x] | [x] |
| 2 | Borders of controls, focus ring, chart marks at least 3:1 | 1.4.11 | Section 6.2 | [x] | [ ] |
| 3 | Information is not given by colour alone (verdicts, types, errors, chart series) | 1.4.1 | 6.1, 6.5 chips, charts | [x] | [x] |
| 4 | Readable fonts, body 13 px with 20 px line height, nothing under 12 px; text spacing can be increased without loss | 1.4.4, 1.4.12 | 6.3 | [x] | [x] |
| 5 | Content reflows at 320 CSS px width (400% zoom) without two-way scrolling, except code blocks and data tables | 1.4.10 | 6.4, D23 | [x] | [x] |
| 6 | Every function works with the keyboard; no keyboard trap; dialogs trap focus intentionally and Esc closes them | 2.1.1, 2.1.2 | 6.5 dialogs, tabs, table rows | [x] | [x] |
| 7 | Visible focus on every interactive element; focused element is not hidden by sticky headers or toasts | 2.4.7, 2.4.11 | 6.5 focus ring | [x] | [x] |
| 8 | Logical focus order (sidebar, header, filters, table, side panel) | 2.4.3 | Figma page 07 annotations | [x] | [x] |
| 9 | "Skip to main content" link; landmarks (navigation, main, complementary) | 2.4.1 | App shell | [x] | [x] |
| 10 | One `h1` per page and headings in order; page titles "Problems - Spring PetClinic - Query Optimizer" | 1.3.1, 2.4.2, 2.4.6 | 5.1 | [x] | [x] |
| 11 | Target size at least 24 x 24 px; buttons 32 px high, 40 px on sign-in and in dialogs | 2.5.8 | 6.4 | [x] | [x] |
| 12 | Every field has a visible label; hints and errors are linked to the field (`aria-describedby`) | 1.3.1, 3.3.2 | 5.11, 6.5 | [x] | [x] |
| 13 | Errors identified in text and with suggestions for correction | 3.3.1, 3.3.3 | 5.11 message catalogue | [x] | [x] |
| 14 | Prevention for important actions: confirmation for new key, cancel, reject, reopen, deactivate | 3.3.4 | C-01 to C-05 | [x] | [ ] |
| 15 | Input is not asked twice; data kept after errors | 3.3.7 | Section 7 | [x] | [x] |
| 16 | Sign-in allows password managers and paste; no cognitive test | 3.3.8 | SCR-01 (`autocomplete`) | [x] | [x] |
| 17 | Status messages announced without moving focus (toasts, progress, filter results count) | 4.1.3 | 5.8, 5.11 | [x] | [x] |
| 18 | Charts and the request strip have text alternatives or a data table | 1.1.1 | 5.6, 5.9 | [x] | [x] |
| 19 | Same navigation and same names on every page | 3.2.3, 3.2.4 | 3.2, glossary | [x] | [x] |
| 20 | Changing a filter does not move focus or open a new page unexpectedly | 3.2.2 | 5.5 | [x] | [x] |
| 21 | No time limit on reading; toasts pause on hover and focus; session expiry returns the user to the same place | 2.2.1 | Section 7 | [x] | [ ] |
| 22 | Language of the page set (`lang="en"`) | 3.1.1 | Templates | - | [x] |
| 23 | No content flashes; motion is short (at most 200 ms), uses the motion tokens, never moves charts or numbers, and is turned off by "reduce motion" | 2.3.1, 2.3.3 (AAA, adopted) | 6.7 Motion, D22; spinners, skeletons | [x] | [x] |
| 24 | Name, role and value of custom controls exposed (steppers, tabs, sortable headers, switcher) | 4.1.2 | 6.5 | [x] | [x] |
| 25 | No critical violations reported by the automated check on the 3 main screens (NFR7) | - | Build check | - | [x] |

"Design" ticks mean the rule is specified in this document; the whole checklist is also a board on Figma page 07,
and rows 6, 8, 9 and 10 are confirmed there
(focus order, landmarks, headings and dialog behaviour annotated on SCR-01, SCR-05, SCR-07, SCR-09; images in
`figma/accessibility/`), and the text contrast of rows 1 and 2 was measured on those frames in both modes. Row 5
(reflow) is designed on Figma page 08 (mobile and watch frames, D23) and checked by `qopt-web/e2e/adaptive/zoom.spec.ts`. "Build" ticks are set only after the check on the running platform; the checks, their date
and the rows that are not yet checked (2, 14, 21) are in [`accessibility-report.md`](accessibility-report.md). Rows 8 and 17 were
checked in the running application on 21 Dec 2026 (report section 1.1); the spoken output of row 17 still needs a
screen reader pass.
