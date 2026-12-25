-- Names and shirt numbers, for the screens. Optional: the platform may send a licence without them.
alter table licence add column nom text;
alter table licence add column numero integer;

create table equipe (
    equipe_id uuid primary key,
    nom       text not null
);
