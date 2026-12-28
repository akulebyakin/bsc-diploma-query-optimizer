# ADR 0104: The offered questions about a problem are prompt templates

- Status: accepted (follows from the owner's report, project thread 2026-12-28)
- Date: 2026-12-28
- Changes ADR 0051: the three offered questions are no longer sent as typed text

## Context
In a usability session "How do I fix it?" on a repeated query was answered with "I can only help with SQL tuning of this
project". The button sent these five words as typed text, so the model decided alone what "it" is and whether the
question is in scope. The scope named SQL only and refused "unrelated code", while the fix of a repeated query is Java
code. The model called no tool before it refused.

## Decision
| Part | Choice |
|---|---|
| "Why is it slow?", "How do I fix it?", "Where is it in the code?" | templates `PROBLEM_WHY_SLOW`, `PROBLEM_FIX`, `PROBLEM_PLACE`: each names the problem, the tool to read and the shape of the answer |
| `PROBLEM_FIX` | one recommended change with a short code block; assumed names are called examples, because the platform does not read the source |
| Scope of the system prompt | changes of the application (Java, mapping, transaction, cache, setting) are in scope; a short question without a subject is about the pinned problem |
| Off-topic questions | still refused in one sentence |

## Alternatives
| Alternative | Why not |
|---|---|
| Change only the system prompt | the offered questions would still depend on how a model reads five words |
| Detect a refusal and ask again | a second paid call, and a text match that breaks with every model |

## Consequences
- The answer to an offered question comes in the language of the browser, as for the other templates.
- A template makes a refusal unlikely, not impossible: the text still comes from a language model.
