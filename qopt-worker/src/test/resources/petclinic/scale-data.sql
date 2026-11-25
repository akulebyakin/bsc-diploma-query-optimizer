-- Downsized copy of bench/petclinic/scale-data.sql for the detection IT (seeded, deterministic):
-- the six PetClinic pet types, 20,000 owners with random 6-letter last names, 2-4 pets per owner, 0-6 visits per pet.
-- 20,000 owners exceed the default full-scan row threshold (10,000) after ANALYZE.
INSERT INTO types (name) VALUES ('cat'), ('dog'), ('lizard'), ('snake'), ('bird'), ('hamster');

SELECT setseed(0.42);

INSERT INTO owners (first_name, last_name, address, city, telephone)
SELECT 'First' || g,
       initcap(string_agg(chr(97 + floor(random() * 26)::int), '' ORDER BY k)),
       g || ' Generated Street',
       'City' || (g % 500),
       lpad((g % 10000000000)::text, 10, '0')
FROM generate_series(1, 20000) AS g
CROSS JOIN generate_series(1, 6) AS k
GROUP BY g
ORDER BY g;

INSERT INTO pets (name, birth_date, type_id, owner_id)
SELECT 'Pet' || o.id || '_' || p,
       date '2015-01-01' + floor(random() * 3650)::int,
       1 + floor(random() * 6)::int,
       o.id
FROM owners o
CROSS JOIN LATERAL generate_series(1, 2 + floor(random() * 3 + 0 * o.id)::int) AS p
ORDER BY o.id, p;

INSERT INTO visits (pet_id, visit_date, description)
SELECT pe.id,
       date '2020-01-01' + floor(random() * 2000)::int,
       'generated visit'
FROM pets pe
CROSS JOIN LATERAL generate_series(1, floor(random() * 7 + 0 * pe.id)::int) AS v
ORDER BY pe.id, v;

ANALYZE;
