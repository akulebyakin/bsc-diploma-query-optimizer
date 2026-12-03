# 06. User guide

The assistant is available only when an administrator has turned it on. If you do not see the button "Explain with
AI assistant" on a problem, it is off. Nothing about it is shown then.

## Ask about a problem
1. Open **Problems** and select a problem (pane or full page).
2. Click **Explain with AI assistant**. The chat panel opens and starts a conversation about this problem.
3. The assistant receives the prepared question for the problem's type ("Explain this full table scan" or "Explain
   this N+1 problem") in your browser's language (English or Russian). While it reads the platform data and writes,
   the panel shows "The assistant is reading the platform data and writing an answer…".
4. Read the answer. Each answer shows:
   - the label **Generated, not tested**: a language model wrote it and nobody checked it;
   - **Read:** the platform objects it used (for example `problem:12`, `verification:302`), so you can open them;
   - **Tools** and **Model**, and "(fallback)" when the second model answered.
5. Ask follow-up questions in the field **Your question** (up to 2000 characters) and click **Send** (or press
   Ctrl+Enter). Write in English or Russian; the answer comes in the language of your question.

## SQL in answers
- "Advice only: the SQL in this answer was not run or tested by the platform." The platform never runs what the
  assistant writes.
- A warning appears when an answer contains a statement that changes data or the schema. Never run such a statement
  on a production database.
- An index or rewrite the assistant mentions is not a platform suggestion. A change counts as faster only after a
  **verification** of a suggestion shows "Improves".

## Rate an answer
Click **Helpful** or **Not helpful** under an answer. You can change your rating.

## Start over
**New conversation** forgets the current one and starts an empty conversation about the same problem. Then click
**Explain this problem** or type a question. A conversation is kept for 24 hours after its last message, and only you
can see it.

## Messages you may see
| Message | Meaning | What to do |
|---|---|---|
| The assistant cannot answer this message because it tries to change the assistant’s instructions… | The message matched a prompt-injection pattern | Rephrase as a question about the project |
| You have sent many messages in a short time. Try again in N seconds. | Per-user limit (default 10 per minute) | Wait N seconds, then **Try again** |
| You have used today’s limit of the assistant. Try again tomorrow. | Daily token budget spent | Wait until midnight UTC |
| The assistant cannot answer right now: no language model responded. Try again in a minute. | Both models failed | **Try again** later; tell an administrator if it persists |
| This conversation has expired. Start a new conversation. | More than 24 h since the last message | **New conversation** |
| The AI assistant is unavailable in the static demo… | You are using the public demo, which has no server | Use a running platform |
