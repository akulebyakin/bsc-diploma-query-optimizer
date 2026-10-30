# Mockups of key stories (Appendix B.5)

Source: Figma file `Vimh7iafmGz68qtNv89SKx`, frames "US2.1 Problem list" (2:2), "US4.1 Start verification" (2:126), "US4.2 Verification result" (3:2). Exported as PNG at 2x (2880 x 1800). All values are examples, not measurements.

| File | Caption |
|---|---|
| `mock_us2_1.png` | Figure B.5.1. Problem list of an endpoint with a detected N+1 pattern and its code location (US2.1) |
| `mock_us4_1.png` | Figure B.5.2. Starting the verification of a suggestion on a separate copy of the database (US4.1) |
| `mock_us4_2.png` | Figure B.5.3. Verification result with a statistically reliable verdict (US4.2) |

Example data follow the PetClinic spike (`bench/petclinic/README.md`): 21 statements per request with 14 repeated `visits` statements (`Pet.visits`, eager) in `OwnerController.processFindForm()`; index suggestion `CREATE INDEX idx_owners_last_name_pattern ON owners (last_name text_pattern_ops)`, because the existing btree index on `owners.last_name` cannot serve a prefix `LIKE` under `en_US.utf8`.

The US4.2 screen uses the verdict rule of ADR 0006 (no-effect zone 0.95-1.05). Appendix A of the BA document still has the earlier US4.2 wording.
