-- PetClinic-shaped test database for the replay ITs (tables and indexes as in the PetClinic PostgreSQL schema.sql of
-- bench/petclinic, data generated like bench/petclinic/scale-data.sql but smaller). Seeded, so the data are the same
-- on every run.
CREATE TABLE types (id serial PRIMARY KEY, name text);
CREATE TABLE owners (
  id serial PRIMARY KEY, first_name text, last_name text, address text, city text, telephone text);
CREATE INDEX ON owners (last_name);
CREATE TABLE pets (
  id serial PRIMARY KEY, name text, birth_date date,
  type_id integer NOT NULL REFERENCES types (id), owner_id integer REFERENCES owners (id));
CREATE INDEX ON pets (name);
CREATE INDEX ON pets (owner_id);
CREATE TABLE visits (
  id serial PRIMARY KEY, pet_id integer REFERENCES pets (id), visit_date date, description text);
CREATE INDEX ON visits (pet_id);

INSERT INTO types (name) VALUES ('cat'), ('dog'), ('lizard'), ('snake'), ('bird'), ('hamster');

SELECT setseed(0.42);

INSERT INTO owners (first_name, last_name, address, city, telephone)
SELECT 'First' || g,
       initcap(string_agg(chr(97 + floor(random() * 26)::int), '' ORDER BY k)),
       g || ' Generated Street',
       'City' || (g % 500),
       lpad(g::text, 10, '0')
FROM generate_series(1, 60000) AS g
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
