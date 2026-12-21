-- Schema part of the injected defects of PetClinic (docs/experiments/evaluation). Run after schema.sql, data.sql and
-- bench/petclinic/scale-data.sql.
-- P-I7: table of the VisitNote entity and its sequence with increment 1 (the entity uses allocationSize = 1)
CREATE SEQUENCE IF NOT EXISTS visit_note_seq INCREMENT BY 1;
CREATE TABLE IF NOT EXISTS visit_notes (
  id       BIGINT PRIMARY KEY,
  visit_id INT,
  note     TEXT
);
-- P-I10: a second index with the same column as idx_visits_pet_id
CREATE INDEX IF NOT EXISTS idx_visits_pet ON visits (pet_id);
ANALYZE;
