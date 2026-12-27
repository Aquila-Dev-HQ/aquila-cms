-- A published entry can carry one pending draft; data_json and slug stay what the public API reads.
-- Same column type as data_json (a CLOB on H2), because Hibernate's schema validation checks it.
alter table cms_entry add column draft_data_json character large object;
alter table cms_entry add column draft_slug varchar(100);
