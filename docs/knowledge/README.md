# Knowledge base

Notes on techniques, facts and ideas that may enter the thesis. Notes are not thesis text: nothing goes into a chapter until its status is `verified` and a source is recorded in `../literature.md`.

## Entry template
```
### Title
- Claim: ...
- Status: verified | UNVERIFIED | opinion
- Source: reference number from literature.md (required for verified)
- Use in thesis: BA section / ADR / experiment, or "future work"
```

Status meaning: `verified` = primary source opened, date noted; `UNVERIFIED` = general knowledge, primary page not yet opened; `opinion` = a judgement or a claim from a secondary text, needs measurement or a source.

## Files
- `finding-problems.md` - how problems are found today (AS-IS, Chapter 1.1)
- `sql-optimization.md` - plans and indexes (recommender, Chapter 1.2)
- `orm-vs-sql.md` - when the ORM layer is replaced (scope boundary)
- `future-work.md` - ideas outside the current scope, with the reason
- `learning-resources.md` - videos, articles, courses and documentation to study, with priority and status

Work items that follow from a note are tracked as issues labelled `thesis-input` and linked from the note.
