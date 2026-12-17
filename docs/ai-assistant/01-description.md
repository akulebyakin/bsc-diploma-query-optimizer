# 01. Description

## Purpose
The platform finds N+1 queries and full table scans, suggests fixes and verifies a fix by replaying the recorded load
on a database copy. Its screens show evidence: a statement with placeholders, a place in code, counts, plans, a
verdict with a confidence interval. A developer who is not a database specialist may not know what a sequential scan
or a ratio interval means. The assistant explains this evidence in plain language and answers follow-up questions.

It is a **support feature** (System level). It is not part of the research claim, which stays "a fix counts only when
a verification measures it" (ADR 0003, 0027).

## Users
Every signed-in role (Developer, Tech lead, DBA, Administrator), once an administrator has turned the assistant on.
Typical questions:
- "Why is this query slow?" from the problem screen (prepared question, one click).
- "What does this verdict mean, and can I accept the suggestion?" for a verification.
- "Which problem should I fix first?"
- General PostgreSQL or Hibernate questions in the context of the project.

## What it does
- **Explains with the platform's data.** It reads problems, suggestions, verification results and a plan comparison
  with five read-only tools. It does not guess ids or numbers.
- **Answers in the user's language.** That is English or Russian, detected from the question. For prepared questions
  it is the browser's language.
- **Labels every answer** "Generated, not tested". Each answer also shows its sources: tools, objects read, model,
  tokens.
- **Marks SQL as advice.** SQL in an answer is never run. Statements that change data are flagged.
- **Remembers the conversation** for 24 h (the last 20 messages).

## What it does not do
- It does not create suggestions, start verifications, accept or reject anything. Those stay with the user and the
  platform's own pipeline (ADR 0027 covers model-proposed candidates, which must pass the verification gate).
- It does not see bind values or data rows. The platform does not store them.
- It does not answer questions outside SQL tuning of the project. It replies with one sentence that it cannot help.
- It does not work in the static demo, which has no server and no model. The panel says so.

## Status
Built and tested with a scripted test double. With the real model it ran 14 of the 15 dialog cases in production on
2026-12-16 ([dialogs](dialogs/README.md)); the load test and the forced failure are not captured (see
[09](09-evidence.md)).
