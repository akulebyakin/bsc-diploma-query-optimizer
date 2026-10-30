# Mockups of key stories (Appendix B.5)

Source: Figma file `Vimh7iafmGz68qtNv89SKx`, frames "US2.1 Problem list" (2:2), "US4.1 Start verification" (2:126), "US4.2 Verification result" (3:2). Exported as PNG at 2x (2880 x 1800). All values are examples, not measurements.

| File | Caption |
|---|---|
| `mock_us2_1.png` | Figure B.5.1. Problem list of an endpoint with a detected N+1 pattern and its code location (US2.1) |
| `mock_us4_1.png` | Figure B.5.2. Starting the verification of a suggestion on a separate copy of the database (US4.1) |
| `mock_us4_2.png` | Figure B.5.3. Verification result with a statistically reliable verdict (US4.2) |

The three screens follow one example from the PetClinic spike (`bench/petclinic/README.md`): the N+1 problem on `Pet.visits` in `OwnerController.processFindForm()` (14 repeated queries of 21 per request), the suggested fix `@BatchSize(size = 20)` on `Pet.visits`, its verification and its result. Screen contents follow the acceptance criteria of US2.1, US4.1 and US4.2 (with US5.1 and US5.2 for the list columns and the before and after comparison) in Appendix A of the BA document (final version).
