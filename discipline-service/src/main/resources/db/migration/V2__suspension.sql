-- Local copies, rebuilt from events. No foreign keys between them and the aggregate.
create table regles_locales (
    reglement_id uuid    not null,
    version      integer not null,
    contenu      jsonb   not null,
    primary key (reglement_id, version)
);

create table match_joue (
    match_id            uuid        primary key,
    competition_id      uuid        not null,
    equipe_domicile_id  uuid        not null,
    equipe_exterieur_id uuid        not null,
    reglement_id        uuid        not null,   -- rule version pinned at kick-off: a match is judged by its own rules
    version_reglement   integer     not null,
    demarre_le          timestamptz not null
);

create table sanction_de_match (
    sanction_id    uuid        primary key,
    match_id       uuid        not null,
    competition_id uuid        not null,
    equipe_id      uuid        not null,
    personne_id    uuid        not null,
    code           text        not null,
    annulee        boolean     not null default false,
    suspension_id  uuid                         -- the suspension it led to: a caution counts only once
);
create index sanction_par_personne on sanction_de_match (personne_id, competition_id);
create index sanction_par_match on sanction_de_match (match_id);
create index sanction_par_suspension on sanction_de_match (suspension_id);

create table suspension (
    id               uuid        primary key,
    personne_id      uuid        not null,
    equipe_id        uuid        not null,
    competition_id   uuid        not null,
    match_origine_id uuid        not null,
    motif            varchar(30) not null,
    matchs_prononces integer     not null check (matchs_prononces > 0),
    matchs_purges    integer     not null check (matchs_purges between 0 and matchs_prononces),
    statut           varchar(20) not null,
    prononcee_le     timestamptz not null,
    version          bigint      not null
);
create index suspension_par_personne on suspension (personne_id);
create index suspension_en_cours on suspension (competition_id, equipe_id) where statut = 'EN_COURS';
