-- Scales the Spring PetClinic PostgreSQL data set for the spike (seeded, deterministic).
-- Run once on a database initialised by PetClinic (schema.sql + data.sql), e.g.:
--   docker exec -i <container> psql -U petclinic -d petclinic -v ON_ERROR_STOP=1 < scale-data.sql
-- Sizes: 100,000 extra owners, 2-4 pets per owner, 0-6 visits per pet.
-- Last names are random 6-letter strings, so a prefix of 3 letters is selective.
-- "0 * o.id" makes random() correlated, otherwise PostgreSQL evaluates it once for all rows.
SELECT setseed(0.42);

INSERT INTO owners (first_name, last_name, address, city, telephone)
SELECT 'First' || g,
       initcap(string_agg(chr(97 + floor(random() * 26)::int), '' ORDER BY k)),
       g || ' Generated Street',
       'City' || (g % 500),
       lpad((g % 10000000000)::text, 10, '0')
FROM generate_series(1, 100000) AS g
CROSS JOIN generate_series(1, 6) AS k
GROUP BY g
ORDER BY g;

INSERT INTO pets (name, birth_date, type_id, owner_id)
SELECT 'Pet' || o.id || '_' || p,
       date '2015-01-01' + floor(random() * 3650)::int,
       1 + floor(random() * 6)::int, -- PetClinic data.sql defines types 1..6
       o.id
FROM owners o
CROSS JOIN LATERAL generate_series(1, 2 + floor(random() * 3 + 0 * o.id)::int) AS p
WHERE o.first_name LIKE 'First%'
ORDER BY o.id, p;

INSERT INTO visits (pet_id, visit_date, description)
SELECT pe.id,
       date '2020-01-01' + floor(random() * 2000)::int,
       'generated visit'
FROM pets pe
CROSS JOIN LATERAL generate_series(1, floor(random() * 7 + 0 * pe.id)::int) AS v
WHERE pe.name LIKE 'Pet%\_%'
ORDER BY pe.id, v;

ANALYZE;
