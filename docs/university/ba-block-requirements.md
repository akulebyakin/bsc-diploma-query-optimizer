# Business Analysis Block Requirements for the Diploma Project (2026/27)

> Faithful Markdown transcription of `originals/ba-block-requirements-2026-27.pdf` (4 pages, English, received 2026-10-29). Wording, tables and values are unchanged; only the layout was converted to Markdown. Summary and interpretation live in `requirements-and-deadlines.md`, not here.

## Structure and description
The student writes the Introduction and two chapters of the future thesis. There are two grading levels, as in the original document: Minimum is the level for grade 5; Maximum is what is added on top of Minimum. Intermediate grades are given for partial completion of Maximum.

Language – the Introduction, Chapter 1 and Chapter 2 are written in English; the defense talk and the presentation slides are also in English.

### Introduction
| Section | What it must contain |
|---|---|
| Relevance and problem | Who has the problem, what the problem is, and why it matters now |
| Goal and objectives | The goal in one sentence; 3–5 objectives agreed with the supervisor |
| Object and subject | The object is the process; the subject is its automatable side |
| Methods | How requirements were gathered (interviews, survey, document analysis, benchmarking) |

### Chapter 1. Analytical part
| Section | Minimum | Maximum |
|---|---|---|
| 1.1 Current state | How the task is solved today, who is involved, where time and data are lost | AS-IS description and a process diagram (BPMN or UML activity), plus a short TO-BE description |
| 1.2 Review of sources | 10+ sources, at least 3 of them scientific; one citation style; analysis, not retelling | Conclusions from the sources are visible in the requirements of Chapter 2; recent sources and standards |
| 1.3 Analysis of analogs | 3+ solutions (commercial and open source), a comparison table on 5+ criteria, and a "what is missing" conclusion | The analogs were actually tried out, with screenshots |
| 1.4 Chapter conclusions | A list of the identified problems and a short statement of what the new solution must be able to do | Each problem is linked to a future epic or KPI |

### Chapter 2. System requirements
| Section | Minimum | Maximum |
|---|---|---|
| 2.1 Vision and goals | Vision statement (2–3 sentences), business goals | 2–4 measurable KPIs with baseline and target values |
| 2.2 Stakeholders and users | Table: role, interest, influence (H/M/L); system users (future scenario actors) are identified | Description of 1–2 personas |
| 2.3 Project scope | In-scope and out-of-scope | Table of assumptions and constraints (3–5 rows: deadlines, resources, access to data and APIs) |
| 2.4 Solution concept | Description of the solution and a context diagram (system, users, external systems) | Table of 2 alternatives with a rationale for the choice |
| 2.5 Functional requirements | List of epics; decomposition of epics into user stories ("As a / I want / So that" format); MoSCoW prioritization for every story; acceptance criteria for all Must stories | acceptance criteria written in Given/When/Then format; layouts (mockups) for 3–4 key stories; traceability goal → epic → story |
| 2.6 Use case scenarios | 1 use case scenario with: actor; precondition; main flow (steps); 1–2 alternative flows | 1 more use case scenario and a system sequence diagram or a process diagram (UML activity) for any of the scenarios |
| 2.7 Non-functional requirements | Performance, security, availability, usability. Each NFR has a measurable indicator with a specific value. | NFRs are linked to KPIs and key stories |
| 2.8 Legal and ethical requirements | Personal data and the legal basis for processing (GDPR), consent of interview participants, licenses | Industry standards (for example, WCAG 2.1 AA), if applicable |
| 2.9 Risks | 5+ project-level risks | Table: probability, impact, mitigation, dependency |
| 2.10 Chapter conclusions | What is fixed in the requirements specification and how the result will be verified | Result evaluation criteria are linked to the KPIs from section 2.1 |

## Volume and grading
The Introduction, Chapter 1 and Chapter 2 take 15–20 pages of main text (Introduction 1–2, Chapter 1 6–8, Chapter 2 8–10), excluding the title page, the list of references and the appendices. Diagrams at original size go in Appendix B.

The criteria weights stay as in the department draft, mapped to the new sections:

**Criteria weights**

| Criterion | Weight | Where we look |
|---|---|---|
| Problem statement | 15% | Introduction |
| Analysis of the subject area and analogs | 20% | Sections 1.1, 1.3 and 2.2 |
| Work with sources | 10% | Section 1.2 |
| Requirements | 35% | Sections 2.1, 2.3, 2.5–2.8 |
| Solution concept and risks | 10% | Sections 2.4, 2.9, 2.10 |
| Defense and formatting | 10% | The whole document, the talk |

A grade of 1–4 is given if there is no goal and objectives, no epics and user stories, the project scope does not reach the minimum complexity criteria, or plagiarism or undeclared AI-generated text is found.

## Submitting the BA block to the expert
The student sends the expert one e-mail with one DOCX file in English (Introduction, Chapter 1, Chapter 2) by 30 October 2026.

**What the file contains**

| Part | Requirements |
|---|---|
| Title page | Topic, full name, supervisor, project type (individual or group) |
| Table of contents | Automatic table of contents with page numbers |
| Introduction, Chapter 1, Chapter 2 | Structure as in the tables above, 15–20 pages |
| List of references | 10+ sources, one style (IEEE or APA), in-text references such as [3] |
| Appendix A. Backlog | Full table of epics and user stories: ID, statement, acceptance criteria, MoSCoW. Must match the text of section 2.5 |
| Appendix B. Diagrams | All diagrams at a readable size, including the sequence diagram (reduced copies are allowed in the text) |
| Statements | Use of AI (which tool and for what); for a group project, a table of individual contributions; if the project is done for an organization or with its data, a note that the organization's written consent was obtained |

**E-mail**

| Field | Value |
|---|---|
| To | Expert e-mail: Katsiaryna Shylina – Katsiaryna.Shylina@esdc.lt; Elena Nekrash – Elena.Nekrash@esdc.lt |
| Subject | Diplom [BA] Surname Name |
| File name | BA_Surname_Name.docx, as a single attachment |
| Body | Full name, topic, supervisor |
| Deadline | By 30 October 2026 inclusive |
