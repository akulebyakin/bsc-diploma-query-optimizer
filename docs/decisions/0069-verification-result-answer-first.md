# ADR 0069: Verification result: answer first

- Status: accepted (owner chose variant B of three mockups, 2026-12-22)
- Date: 2026-12-22
- Amends D19 (two columns on SCR-09) and ADR 0058 (I-08 next to a disabled "Accept")

## Context
The owner asked for a review of SCR-09 and layouts to choose from
([canvas](https://claude.ai/artifact/1XPR7TwZyoJ9K7Eb2QUe5k)). Findings: the title was the same for every result and
the fix stood in a small grey line without "Copy"; tiles and two charts told the same thing three times; the certainty
chart used the ratio (0.12) while the tile showed the speedup (8.1x); "Reopen decision" was the loudest button.

## Options
| Criterion | A. Same grid, one chart | B. Answer first, one column | C. Before and after side by side |
|---|---|---|---|
| Fix, answer and decision on one screen | yes | yes | yes |
| Text and blocks | fewer | fewest | fewer |
| Several statements in one fix (N+1) | fits | fits | does not fit two columns |
| Change | small | the whole page body | the page body, plain words for plan nodes |

## Decision
B.

| Part | Choice |
|---|---|
| Title | name of the suggestion; the fix under it with "Copy the fix" |
| Answer | verdict chip, speedup, its 95% range in the same unit, bars to the medians with one dot per run |
| Not certain | the range is the large line, not a single number |
| Decision | one line with the buttons; no "Accept" at all unless the verdict is "Improves" (the API refuses it too) |
| Evidence | tabs Numbers, Plans, Conditions, History; sections on a phone; the open one in `?show=` |
| Charts | HTML and CSS; `CertaintyChart` and `RunsChart` removed, and with them the last use of Recharts |

## Consequences
- The verdict sentence of "Improves" moves behind the "i"; the other verdicts keep theirs in the decision line.
- Plans, conditions and history take one click.
- The ratio and the band 0.95 to 1.05 are no longer drawn; the "i" names the 5% limit.
- Figma frames of SCR-09 and the visual snapshots `scr-09*` show the old layout until they are renewed (Docker).
