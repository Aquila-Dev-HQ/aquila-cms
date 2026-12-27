-- Fails unless the site's own migrations ran first.
create table site_using_thing (
    id bigint primary key,
    site_id bigint not null references site_thing (id)
);
