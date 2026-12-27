-- Fails unless demo-module ran first.
create table other_thing (
    id bigint primary key,
    demo_id bigint not null references demo_thing (id)
);
