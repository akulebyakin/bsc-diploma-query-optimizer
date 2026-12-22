# 06. User guide

The assistant is available only when an administrator has turned it on. If you do not see the button "Explain with
AI assistant" on a problem, it is off. Nothing about it is shown then.

## Ask about a problem
1. Open **Problems**. While the assistant is on, a hint "AI assistant is on for this project" is shown above the
   list; **Explain the top problem** opens the first problem with the chat started, and the cross hides the hint in
   this browser (ADR 0051).
2. Select a problem (pane or full page) and click **Explain with AI assistant** under its title, or one of the offered
   questions under it ("Why is it slow?", "How do I fix it?", "Where is it in the code?"), which is sent as your
   question. In the detail pane the chat replaces the problem details (**Back to the problem** returns); on the full
   page and on phones it opens as a dialog.
3. The assistant receives the prepared question for the problem's type ("Explain this full table scan" or "Explain
   this N+1 problem") in your browser's language (English or Russian). While it reads the platform data and writes,
   the panel shows "The assistant is reading the platform data and writing an answer…".
4. Read the answer. Each answer shows:
   - the label **Generated, not tested**: a language model wrote it and nobody checked it;
   - **Read:** the platform objects it used (for example `problem:12`, `verification:302`), so you can open them;
   - **Tools** and **Model**, and "(fallback)" when the second model answered.
5. Ask follow-up questions in the field **Your question** (up to 2000 characters) and click **Send** (or press
   Ctrl+Enter). Write in English or Russian; the answer comes in the language of your question.

## Ask about a suggestion
Click **Explain** at a suggestion: on its card in a problem, in the **Suggestions** list, or on **Verify suggestion**.
The assistant says what would change and where, why it should help, what it can cost, and what its last verification
says (ADR 0068).

## Dictate a question
In Chrome, Edge and Safari a **Dictate** button is next to **Send** (Firefox has no speech recognition, so the button
is not shown there). Click it and speak: the words appear in **Your question** as you talk, after any text already
there. Click **Stop dictation** when you are done, correct the text if needed and click **Send**; nothing is sent by
voice alone. The language is your browser's language (English or Russian). The first time, the browser asks for the
microphone. The browser recognizes the speech itself: in Chrome and Edge the audio goes to the browser maker's speech
service (Google for Chrome), never to the platform (ADR 0053).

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

## Earlier conversations
Opening the assistant again on the same problem continues your last conversation about it. **History (N)**, next to
**New conversation** (in the pane header, or at the foot of the dialog), lists your conversations in this project with
the first question, the problem number and the time; click one to open it. The list is kept in this browser only
(ids and titles, no answers), so it does not follow you to another device. A conversation older than 24 hours after
its last message is gone on the server: it drops out of the list and a new one starts (ADR 0052).

## Choose the models (administrators)
**Administration > Assistant** shows the main model, which answers every message, and the fallback, which answers
when the main model fails. Each card says where its settings come from: **Set here**, **From the deployment** or
**Not configured**. To change a model, choose the provider, type the model id (for example `gpt-4.1-mini`) and the
key, then **Test connection**: it sends one short request and shows whether the model answered and how long it took.
**Save** applies it from the next message, for every user, without a restart. The key is never shown again, only its
last four characters; leave the field empty to keep it. **Remove** goes back to the settings of the deployment (ADR
0054).

## Messages you may see
| Message | Meaning | What to do |
|---|---|---|
| The assistant cannot answer this message because it tries to change the assistant’s instructions… | The message matched a prompt-injection pattern | Rephrase as a question about the project |
| You have sent many messages in a short time. Try again in N seconds. | Per-user limit (default 10 per minute) | Wait N seconds, then **Try again** |
| You have used today’s limit of the assistant. Try again tomorrow. | Daily token budget spent | Wait until midnight UTC |
| The assistant cannot answer right now: no language model responded. Try again in a minute. | Both models failed | **Try again** later; tell an administrator if it persists |
| This conversation has expired. Start a new conversation. | More than 24 h since the last message | **New conversation** |
| The AI assistant is unavailable in the static demo… | You are using the public demo, which has no server | Use a running platform |
