-- Copy of an application database for the verification workflow test (VerificationWorkflowIT): the owners table
-- of PetClinic with 20000 generated rows and no index on last_name, so a prefix LIKE reads the whole table.
CREATE TABLE owners (
    id         integer PRIMARY KEY,
    first_name varchar(30) NOT NULL,
    last_name  varchar(30) NOT NULL,
    city       varchar(80) NOT NULL
);
INSERT INTO owners (id, first_name, last_name, city)
SELECT g, 'First' || g, (ARRAY['Davis', 'Franklin', 'Black', 'Coleman', 'Escobito', 'Schroeder', 'Estaban',
                               'McTavish', 'Rodriquez', 'Leary'])[1 + g % 10] || lpad((g % 997)::text, 3, '0'),
       'City' || (g % 50)
FROM generate_series(1, 20000) AS g;
ANALYZE owners;
