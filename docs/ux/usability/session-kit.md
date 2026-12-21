# Usability session kit

Everything the moderator needs to run the sessions planned in
[UX specification, section 9](../ux-specification.md#9-usability-testing). Results go into
[`usability-results.xlsx`](usability-results.xlsx) and then into section 9.7. Nothing in this folder is a result:
no number may be entered that did not come from a real session.

Participant-facing text (tasks, SUS) is given in English and Russian. The Russian SUS is the author's translation, not
a validated one; say so in the limitations if it is used.

## 1. Participants (5, section 9.3)

| Slot | Profile | Needed for |
|---|---|---|
| P1-P4 | Backend developer, Java + Spring, 2+ years | T1-T5 |
| P5 (at least one) | Tech lead or senior engineer | T5 is the key task; also T1-T4 |

Exclude anyone who helped design the platform. Record only role and years of experience: no names in the repository.
Consent forms, recordings and raw notes stay in `private/` (git-ignored).

## 2. Before each session (10 min)

- [ ] Medium chosen and the same for all participants: Figma prototype, page 06
      ([SC1 Connect](https://www.figma.com/proto/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=64-3&starting-point-node-id=64%3A3),
      [SC2 Verify](https://www.figma.com/proto/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=64-240&starting-point-node-id=64%3A240),
      [SC3 Decide](https://www.figma.com/proto/UJrrlZOtzOHSes5kJs2CeV/Query-Optimizer-UX?node-id=64-570&starting-point-node-id=64%3A570)),
      or the running platform with PetClinic demo data (`docs/demo-account.md`; refresh the dates first).
- [ ] The states the tasks need are reachable: an "Improves" and an "Inconclusive" result (T4), one "Improves" and
      one "Makes it worse" suggestion awaiting a decision (T5), signed in as a tech lead for T5.
- [ ] Prototype reset to its start frame; browser zoom 100 %; notifications off.
- [ ] Stopwatch, this script, a blank session sheet (section 7), the SUS form.
- [ ] Recording only if the participant agrees.

## 3. Introduction and consent (read aloud, ~3 min)

> Thank you for helping. I am testing a tool, not you: if something is hard, that is a problem of the design, and
> that is exactly what I need to find. I will give you five short tasks. Please think aloud: say what you look for,
> what you expect and what surprises you. I will mostly stay quiet; if you are stuck I may give a hint, but please try
> first. The session takes about 40 minutes. I record only your role, years of experience, times, errors and your
> answers; no name. [If recording:] May I record the screen and audio? The recording is kept privately and deleted
> after the thesis is graded. You can stop at any time without giving a reason. Do you agree to take part?

Note "consent: yes / recording: yes/no" on the session sheet. A written form, if used, goes to `private/`.

Background questions: current role; years with Java/Spring; how you now find slow database queries
(tools); have you approved or reviewed performance fixes for others?

## 4. Moderator rules

- Read each task card exactly as written; hand it over or paste it into the chat. Start the stopwatch when the
  participant finishes reading; stop when they say "done" or give up.
- Do not help unless the participant is stuck for **2 minutes** or asks. Any hint makes the task "with help"
  (partial). Count hints.
- Answer questions with a question ("What would you expect?"). Do not name screens or buttons.
- Count as an error: a navigation the participant had to undo, a validation message shown, a wrong answer.
- Write down every problem you observe with the screen ID (SCR-xx) and a quote if possible.

## 5. Tasks (cards)

| ID | Card (EN) | Card (RU) | Success when | Record |
|---|---|---|---|---|
| T1 | Your team wants to connect the service Spring PetClinic. Register it and find the settings you would give to the application. | Ваша команда хочет подключить сервис Spring PetClinic. Зарегистрируйте его и найдите настройки, которые вы передали бы приложению. | Key copied and the 4 settings located | S/P/F, time, errors, hints |
| T2 | Users say the owners search page is slow. Find the code that causes most of the database time. | Пользователи жалуются, что страница поиска владельцев работает медленно. Найдите код, который создаёт большую часть нагрузки на базу данных. | Names `OwnerController.processFindForm()` and the `Pet.visits` mapping | S/P/F, time, errors, hints (H1) |
| T3 | Test whether loading visits in batches helps. Use 20 runs. | Проверьте, помогает ли загрузка визитов пакетами. Используйте 20 запусков. | Verification started with 20 runs | S/P/F, time, validation errors (H3) |
| T4 | Does the change help? How sure is the result? (ask on the "Improves" result, then on the "Inconclusive" one) | Помогает ли изменение? Насколько надёжен результат? (сначала на результате «Improves», затем на «Inconclusive») | Correct verdict and certainty for **both** | Two answers correct yes/no (H2) |
| T5 | As tech lead, decide on the two tested suggestions. | Как техлид, примите решение по двум проверенным предложениям. | Accepts the first; rejects the second with a reason; explains why Accept is disabled | S/P/F, time, errors, the explanation in their words (H4) |

After T5, if the participant did not comment on it, ask: "Why could you not accept the second one?"

## 6. SUS questionnaire (after T5, on paper or a form)

Scale 1 = strongly disagree ... 5 = strongly agree. One answer per item; do not skip.

| # | English (Brooke 1996) | Русский (перевод автора) |
|---|---|---|
| 1 | I think that I would like to use this system frequently. | Думаю, я хотел(а) бы часто пользоваться этой системой. |
| 2 | I found the system unnecessarily complex. | Система показалась мне излишне сложной. |
| 3 | I thought the system was easy to use. | Мне было легко пользоваться системой. |
| 4 | I think that I would need the support of a technical person to be able to use this system. | Думаю, без помощи технического специалиста я не смогу пользоваться этой системой. |
| 5 | I found the various functions in this system were well integrated. | Функции системы хорошо связаны между собой. |
| 6 | I thought there was too much inconsistency in this system. | В системе слишком много несогласованности. |
| 7 | I would imagine that most people would learn to use this system very quickly. | Думаю, большинство людей очень быстро освоят эту систему. |
| 8 | I found the system very cumbersome to use. | Пользоваться системой очень неудобно. |
| 9 | I felt very confident using the system. | Я чувствовал(а) себя уверенно, работая с системой. |
| 10 | I needed to learn a lot of things before I could get going with this system. | Мне пришлось многое узнать, прежде чем начать работать с системой. |

Score: odd items (answer - 1), even items (5 - answer), sum x 2.5 = 0-100. The workbook computes it.

## 7. Debrief (~5 min) and session sheet

Ask: "What was hardest?" "What would you change first?" "Was anything surprising in the result screen?"

Session sheet (one per participant, kept in `private/`): P-id, date, format, medium; per task S/P/F, time (s),
errors, hints, notes; observed problems (screen, quote); debrief answers. Transfer the numbers to the workbook the
same day.

## 8. After all sessions

1. In the workbook, enter each problem once in *Problems* with severity (4 blocks, 3 major, 2 minor, 1 cosmetic) and
   participants affected; priority is computed. Fix severity 4 and problems affecting 3+ participants first.
2. Change the prototype for those problems; note the change and, if possible, re-check it with one participant.
3. Copy the *Summary* sheet into section 9.7 (participants, task table, SUS, hypotheses, problems and changes), add
   design decisions to section 10 and a `LOG.md` entry. Report hypotheses that were not supported.
