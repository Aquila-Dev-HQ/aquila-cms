-- A published entry can carry one pending draft; data_json and slug stay what the public API reads.
alter table cms_entry add column draft_data_json text;
alter table cms_entry add column draft_slug varchar(100);
