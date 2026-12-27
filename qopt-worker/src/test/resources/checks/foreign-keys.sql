-- Foreign keys with and without a usable index (check C21); the names say which keys the check must return.
CREATE SCHEMA fk;
CREATE TABLE fk.parent (id INT PRIMARY KEY, a INT, b INT, UNIQUE (a, b));
CREATE TABLE fk.child (
  id       INT PRIMARY KEY,
  plain    INT CONSTRAINT missing_no_index REFERENCES fk.parent (id),
  second   INT CONSTRAINT missing_second_in_index REFERENCES fk.parent (id),
  partly   INT CONSTRAINT missing_partial_index REFERENCES fk.parent (id),
  first    INT CONSTRAINT ok_first_in_index REFERENCES fk.parent (id),
  not_null INT CONSTRAINT ok_index_without_nulls REFERENCES fk.parent (id),
  a        INT,
  b        INT,
  c        INT,
  d        INT,
  CONSTRAINT ok_two_columns FOREIGN KEY (a, b) REFERENCES fk.parent (a, b),
  CONSTRAINT missing_two_columns FOREIGN KEY (c, d) REFERENCES fk.parent (a, b)
);
CREATE INDEX ON fk.child (first, second);
CREATE INDEX ON fk.child (partly) WHERE id > 10;
CREATE INDEX ON fk.child (not_null) WHERE not_null IS NOT NULL;
CREATE INDEX ON fk.child (b, a, id);
CREATE INDEX ON fk.child (c, id, d);
