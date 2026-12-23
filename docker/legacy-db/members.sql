-- The table the legacy Member entity maps to, with 500 made-up members to migrate. The original only
-- had an in-memory database with one row. Ids start at 1000 to stay clear of the demo members.
create table Member (
    id           bigint       primary key,
    name         varchar(25)  not null,
    email        varchar(255) not null unique,
    phone_number varchar(12)  not null
);

insert into Member (id, name, email, phone_number)
select 1000 + n,
       (array['Ada','Ben','Chloe','David','Elena','Farid','Grace','Hugo','Ines','Jonas','Kavya','Liam','Maya',
              'Noah','Olivia','Priya','Quinn','Rosa','Sam','Tara'])[1 + n % 20]
       || ' ' ||
       (array['Adams','Brown','Costa','Dubois','Evans','Fischer','Garcia','Hughes','Ito','Jensen','Khan','Lopez',
              'Martin','Nguyen','Okafor','Patel','Quigley','Rossi','Silva','Turner','Ueda','Vega','Weber','Xu',
              'Young'])[1 + n / 20],
       'member' || (1000 + n) || '@example.com',
       '212555' || lpad(n::text, 4, '0')
from generate_series(0, 499) as n;
