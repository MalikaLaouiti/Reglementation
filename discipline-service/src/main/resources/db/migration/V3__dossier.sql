alter table match_joue add column cloturee_le timestamptz; -- deadlines run from here

-- Reserves on the match sheet. The club must confirm them, which opens a dossier.
create table reserve_de_match (
    reserve_id uuid    primary key,
    match_id   uuid    not null,
    equipe_id  uuid    not null,
    technique  boolean not null
);

-- Projections of the platform Players service: who may act for a club.
create table licence (
    joueur_id uuid not null,
    equipe_id uuid not null,
    primary key (joueur_id, equipe_id)
);

create table encadrement (
    entraineur_id text not null,
    equipe_id     uuid not null,
    primary key (entraineur_id, equipe_id)
);

create table dossier_de_reclamation (
    id                  uuid        primary key,
    match_id            uuid        not null,
    competition_id      uuid        not null,
    type                varchar(30) not null,
    statut              varchar(20) not null,
    instance            integer     not null check (instance in (1, 2)), -- 2: appeal
    deposant_id         text,
    role_deposant       varchar(20) not null,
    equipe_deposante_id uuid,                    -- null for the referee's report
    cible_type          varchar(20) not null,
    cible_id            uuid        not null,
    motif               text        not null,
    depose_le           timestamptz not null,
    appel_limite        timestamptz,
    version             bigint      not null
);
-- A club contests the same thing once; after that it appeals. Null clubs (reports) never collide.
create unique index dossier_unique on dossier_de_reclamation (match_id, equipe_deposante_id, cible_type, cible_id);
create index dossier_par_statut on dossier_de_reclamation (statut);

create table defense (
    dossier_id uuid        not null references dossier_de_reclamation (id),
    equipe_id  uuid        not null,
    auteur_id  text        not null,
    texte      text        not null,
    deposee_le timestamptz not null
);
create index defense_par_dossier on defense (dossier_id);

create table decision (
    dossier_id        uuid        not null references dossier_de_reclamation (id),
    instance          integer     not null,
    verdict           varchar(20) not null,
    effet             varchar(20) not null,
    equipe_id         uuid,
    personne_id       uuid,
    matchs_suspension integer,
    motif             text        not null,
    decideur_id       text        not null,
    rendue_le         timestamptz not null,
    unique (dossier_id, instance)
);

-- Audit trail: rows are only ever added.
create table journal_dossier (
    seq        bigserial   primary key,
    dossier_id uuid        not null,
    action     varchar(30) not null,
    acteur_id  text,
    detail     text,
    le         timestamptz not null
);
create index journal_par_dossier on journal_dossier (dossier_id, seq);

create function journal_en_ajout_seul() returns trigger language plpgsql as $$
begin
    raise exception 'journal_dossier est en ajout seul';
end $$;
create trigger journal_en_ajout_seul before update or delete or truncate on journal_dossier
    for each statement execute function journal_en_ajout_seul();
