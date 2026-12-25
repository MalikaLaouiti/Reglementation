-- Minute and reason of a sanction, shown to the committee. Null for the sanctions received before this version.
alter table sanction_de_match add column minute integer;
alter table sanction_de_match add column motif text;
