-- Test data of the example: 50,000 visits without an index on description or pet_id.
create table owners(id int primary key, last_name text);
create table visits(id int primary key, pet_id int, visit_date date, description text);
insert into owners select g, 'n'||g from generate_series(1,5000) g;
insert into visits select g, g%5000, date '2020-01-01' + g%1000, 'd'||g from generate_series(1,50000) g;
analyze;
