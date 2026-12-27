-- The author's list of links (@CmsRecords): the whole list is JSON text in this one column. The length is the one in
-- Author's @Column(length = 20000).
alter table author add column links varchar(20000);
