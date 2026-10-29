# Requirements and deadlines (summary)

Summary of the university documents in this folder, received 2026-10-29. Exact wording: `ba-block-requirements.md`, `defense-requirements.md`, `ehu-writing-rules.md`, `diploma-application.md`. Items marked "not in the documents" come from the supervisor's message or earlier repo notes and still need written confirmation.

## Project identity
| Item | Value | Source |
|---|---|---|
| Topic (EN) | Web Platform for Automated Detection and Empirically Verified Optimization of Inefficient Database Queries in Java Applications | application |
| Topic (RU) | Веб-платформа для автоматического выявления и экспериментально верифицированной оптимизации неэффективных запросов к базе данных в Java-приложениях | application |
| Student | Andrei Kulebiakin (Кулебякин Андрей), 5th year, programme "Informatics" (Информатика), constant-session form | application |
| Work type | Diploma **project** (дипломный проект); EHU rules call this a bachelor project: theoretical part plus project part | application; EHU rules 1.1 |
| Level | Bachelor (bachelor project) | application ("дипломный проект", programme), EHU rules 1.1; title page wording BACHELOR THESIS/PROJECT |
| Supervisor | Юрій Валентинович Міщеряков, professor, Kharkiv National University of Radio Electronics (ХНУРЭ), Candidate of Technical Sciences (к.т.н., PhD equivalent), speciality: computer-aided design systems | application |
| Supervisor, English spelling | Yurii Mishcheriakov (Ukrainian national transliteration of Юрій Міщеряков); the application gives only the Cyrillic form, so confirm his preferred spelling | derived |
| Project type | Individual | BA document title page |

## Deadlines
| Date | What | Source |
|---|---|---|
| **2026-10-30 (Fri), inclusive** | BA block: one e-mail with one DOCX, English (Introduction, Chapter 1, Chapter 2) | BA requirements |
| 2026-11-09..17 | Online BA defense, English talk | supervisor's message; **not in the documents** (defense PDF has no date) |
| not set | Implementation, experiments, final thesis, upload to the EHU repository | not in the documents; agree with the supervisor |

## BA block (due 2026-10-30)
- **Content:** Introduction (relevance and problem, goal and 3-5 objectives, object and subject, methods), Chapter 1 (1.1-1.4), Chapter 2 (2.1-2.10), with a Minimum (grade 5) and a Maximum level per section; see `ba-block-requirements.md`.
- **Volume:** 15-20 pages of main text: Introduction 1-2, Chapter 1 6-8, Chapter 2 8-10; title page, references and appendices not counted. Full-size diagrams go to Appendix B.
- **File:** title page (topic, full name, supervisor, individual/group), automatic TOC with page numbers, main text, list of references (10+ sources, 3+ scientific, one style: **IEEE or APA**, in-text references like [3]), Appendix A backlog (ID, statement, acceptance criteria, MoSCoW; **must match section 2.5**), Appendix B diagrams (including the sequence diagram), statements (AI use; group contributions - not applicable; organization consent - only if done for an organization or with its data).
- **E-mail:** to the experts Katsiaryna Shylina (Katsiaryna.Shylina@esdc.lt) and Elena Nekrash (Elena.Nekrash@esdc.lt); subject `Diplom [BA] Kulebiakin Andrei`; single attachment `BA_Kulebiakin_Andrei.docx`; body: full name, topic, supervisor. The document lists both addresses under "Expert e-mail" without saying whether to send to one or both; sending one e-mail to both is the safe reading (confirm).
- **Grading weights:** problem statement 15% (Introduction); subject area and analogs 20% (1.1, 1.3, 2.2); sources 10% (1.2); requirements 35% (2.1, 2.3, 2.5-2.8); concept and risks 10% (2.4, 2.9, 2.10); defense and formatting 10%.
- **Automatic grade 1-4** if: no goal and objectives, no epics and user stories, scope below the minimum complexity criteria, plagiarism, or **undeclared AI-generated text**.

### Maximum-level items worth checking in the BA document
AS-IS process diagram (BPMN or UML activity) plus TO-BE; source conclusions visible in Chapter 2 requirements; analogs actually tried, with screenshots; each problem linked to an epic or KPI; 2-4 KPIs with baseline and target; 1-2 personas; assumptions and constraints table (3-5 rows); 2 alternatives with rationale; Given/When/Then criteria; mockups for 3-4 key stories; traceability goal → epic → story; a second use case and a sequence or activity diagram; NFRs linked to KPIs and stories; WCAG 2.1 AA if applicable; risk table with probability, impact, mitigation, dependency; evaluation criteria linked to KPIs.

## AI-use rule
The BA file must contain a statement on the use of AI: **which tool and for what**. Undeclared AI-generated text leads to a grade of 1-4. The statement must therefore name the tools truthfully. This is the one place where tool names are required; the repo rule against AI attribution (`AGENTS.md`) has an explicit exception for it.

## Defense
- Talk **5-7 minutes**, English, title slide + **8 content slides**, English slides. Backup slides after the talk: full analog table, full backlog, risk table, full use case text.
- Slide plan: 1 topic/problem/relevance with one number showing scale (Introduction); 2 goal, objectives, object, subject; 3 current process and stakeholders (1.1, 2.2); 4 analogs, 3-4 criteria, what is missing (1.3-1.4); 5 vision, goals with KPIs, scope (2.1, 2.3); 6 epics, key stories, key use case (2.5-2.6); 7 key NFRs and legal requirements (2.7-2.8); 8 context diagram and top 3 risks (2.4, 2.9).
- Rules: one idea per slide, at most 30 words, large diagrams; each slide cites its thesis section in small font at the bottom; the chain problem → goal → KPI → epic must be visible.
- Prepare answers to the seven typical questions in `defense-requirements.md`.

## Final thesis (EHU rules, 2025)
- **Volume:** theoretical part of a bachelor project usually 20-30 sheets (36-54 thousand characters with spaces), excluding title page, annotations, references and appendices. Shorter works are not admitted to the defense.
- **Structure:** title page, declaration, annotation (English only for an English work: author, title, keywords, text up to 2000 characters with goal and objectives, object and subject, methods, conclusions), contents, list of abbreviations (optional), introduction, main part, conclusion, references, appendices (optional), electronic version of the written part and of the project part.
- **Formatting:** Times New Roman 12 pt, 1.5 line spacing, A4 one-sided; tables and captions may be 1-2 pt smaller; footnotes TNR 10 pt, single spacing. Margins: left >= 25 mm, right >= 10 mm, top >= 20 mm, bottom >= 20 mm; justified text. Structural headings (CONTENTS, INTRODUCTION, CONCLUSION, REFERENCES, APPENDICES) and section headings in bold capitals, centred, no "Chapter" word, no final period. Each section and each structural part starts on a new page.
- **Numbering:** arabic, continuous from the title page (no number printed on the title page; numbers top right). Figures "Fig. 1.2" under the figure, tables "Table 1.2" top right above the table title, numbered within the section or appendix. Every table and figure is referenced in the text.
- **References (EHU default):** Chicago style, notes and bibliography, 16th edition: footnote numbers in superscript, continuous numbering; bibliography alphabetical, Cyrillic sources first, then Latin-script sources.
- **Submission:** PDF of the theoretical part with appendices plus the project part in its original format, uploaded to https://talpykla.elaba.lt together with the filled and signed declaration (template: `ehu-writing-rules.md`, Appendix 5). The declaration is a separate document outside page numbering.

## Conflicts between documents
| Topic | Document A | Document B | Working assumption |
|---|---|---|---|
| Citation style | BA requirements: IEEE or APA, in-text [3] | EHU rules: Chicago notes and bibliography, 16th ed. | BA block: IEEE (department document is specific to it). Final thesis: ask the supervisor whether the department's IEEE/APA rule also applies |
| Talk length | Earlier message: 5 min | Defense PDF: 5-7 min | Prepare for 5 min, stay within 5-7 |
| Appendix labels | BA requirements: Appendix A, Appendix B | EHU rules: Приложение 1, 2 ... | BA block: A and B as required |
| Page volume | BA block: 15-20 pages for Introduction + Ch. 1-2 | EHU rules: bachelor project theoretical part 20-30 sheets | Both hold: BA block now, the full thesis later grows to >= 20 sheets |

## Open questions after reading the documents
Resolved by the documents: deadline (2026-10-30 inclusive); recipients, subject, file name and body of the e-mail; page limits; level (bachelor project); talk length (5-7 min) and slide count; grading weights; AI-use statement content; supervisor's name in Cyrillic, position, affiliation and degree.

Still open:
1. English spelling of the supervisor's name and how to write his degree on the title page.
2. Send the BA e-mail to both experts or to one.
3. Citation style for the final thesis (IEEE vs. Chicago).
4. Exact defense date and format (online per the earlier message; not in the documents).
5. Deadlines for implementation, experiments, the final thesis and the repository upload.
6. Whether the final thesis follows the EHU title page template (Appendix 1.4) and which academic department to name.
