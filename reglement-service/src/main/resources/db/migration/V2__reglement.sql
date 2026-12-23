create table reglement (
    id      uuid    primary key,
    nom     text    not null,
    sport   text    not null,
    version bigint  not null           -- optimistic locking
);

create table version_reglement (
    id           uuid        primary key,
    reglement_id uuid        not null references reglement (id),
    numero       integer     not null,
    statut       varchar(20) not null,
    date_effet   date        not null,
    contenu      jsonb       not null, -- sport profile, catalogues, scale, format, deadlines, rules
    publiee_le   timestamptz,
    unique (reglement_id, numero)
);

-- At most one draft and one version in force per regulation.
create unique index un_brouillon on version_reglement (reglement_id) where statut = 'BROUILLON';
create unique index une_publiee on version_reglement (reglement_id) where statut = 'PUBLIEE';
