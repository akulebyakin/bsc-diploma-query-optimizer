-- Seeded synthetic data for the JHipster sample app on PostgreSQL (docs/experiments/evaluation). Run after Liquibase
-- created the schema (first start of the app with contexts "dev", no faker data).
-- Sizes: 20,000 bank accounts, 500,000 operations (25 per account), 300 labels, 0-2 labels per operation.
SELECT setseed(0.42);

INSERT INTO bank_account (id, name, balance, user_id)
SELECT 100000 + g, 'Account ' || g || ' ' || left(md5(g::text), 6), round((random() * 10000)::numeric, 2), null
FROM generate_series(1, 20000) g;

INSERT INTO label (id, label) SELECT 100000 + g, 'label-' || g FROM generate_series(1, 300) g;

INSERT INTO operation (id, date, description, amount, bank_account_id)
SELECT 1000000 + g,
       timestamp with time zone '2020-01-01 00:00:00+00' + (floor(random() * 2000 + 0 * g) || ' days')::interval
                                         + (floor(random() * 86400 + 0 * g) || ' seconds')::interval,
       'operation ' || g, round((random() * 2000 - 1000)::numeric, 2), 100000 + 1 + (g % 20000)
FROM generate_series(1, 500000) g;

INSERT INTO rel_operation__label (operation_id, label_id)
SELECT DISTINCT o.id, 100000 + 1 + floor(random() * 300 + 0 * o.id)::int
FROM operation o CROSS JOIN LATERAL generate_series(1, floor(random() * 3 + 0 * o.id)::int) k
WHERE o.id > 1000000;

-- the application's ids come from sequence_generator (increment 50): move it past the generated ids
SELECT setval('sequence_generator', 2000000);
ANALYZE;
