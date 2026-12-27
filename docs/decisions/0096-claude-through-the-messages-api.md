# ADR 0096: Claude through Anthropic's Messages API

- Status: accepted (asked for by the owner on 2026-12-27: Claude as the first model of the assistant)
- Date: 2026-12-27
- Amends ADR 0046 (one client for the OpenAI-compatible protocol) and ADR 0054 ("no new client code")

## Context
Administration > Assistant already offers Anthropic, through its OpenAI-compatible endpoint. Current Claude models think
before they answer, and that endpoint ignores the effort setting. Thinking counts towards the output limit (1200 tokens)
and the timeout (20 s), so an answer could be cut off.

## Options
| Criterion | A. OpenAI-compatible endpoint | B. Messages API over the JDK `HttpClient` | C. Messages API with Anthropic's Java SDK |
|---|---|---|---|
| Effort can be set | no | yes | yes |
| Thinking returned with the tool results | no | yes | yes |
| New dependencies | none | none | SDK (core jar 56 MB), Kotlin, Jackson 2 |
| New code | none | one client | one client |

## Decision
Option B. ADR 0046 chose the JDK client to avoid dependencies for a single call; that still holds.

- `https://api.anthropic.com/v1` is asked through `POST /messages` (`AnthropicClient`), every other address through
  Chat Completions as before, a proxy with Claude models included.
- The content of a turn that calls tools goes back unchanged, thinking included. In the last round the tools stay in the
  request with `tool_choice: none`, because Claude refuses thinking blocks after a change of the tools.
- `max_tokens` is the output limit plus 2000 tokens for thinking.
- A refusal, or an answer without text, goes to the fallback model like any other failure.
- Choosing Anthropic in the settings fills in `claude-haiku-5-5`, effort `low` and its prices; the administrator can
  change them.

## Consequences
- Claude can be the first model with only a key entered in the web interface; OpenAI stays the fallback.
- Two protocols to maintain. `ProviderHttp` holds what they share.
- Tested against a local server, not yet with a real key. The quality of the answers against Gemini is not measured.
- A key that is not bound to one workspace needs a header the client does not send; create the key in a workspace.
