-- The full match sheet (Laws 3, 5, 7, 10, 12) and the local projections it needs.
alter table feuille_de_match
    add column competition_id       uuid        not null,
    add column equipe_domicile_id   uuid        not null,
    add column equipe_exterieur_id  uuid        not null,
    add column phase                varchar(20),
    add column periode_courante     integer     not null default 0,
    add column en_attente_departage boolean     not null default false,
    add column motif_fin            varchar(20),
    add column terminee_le          timestamptz,
    add column cloturee_le          timestamptz,
    add column rapport              text;

create table inscription (
    id          uuid        primary key,
    feuille_id  uuid        not null references feuille_de_match (id),
    equipe_id   uuid        not null,
    personne_id uuid        not null,
    role        varchar(20) not null,
    capitaine   boolean     not null,
    sur_terrain boolean     not null,
    a_joue      boolean     not null,
    exclu       boolean     not null,
    unique (feuille_id, personne_id)
);

create table faute (
    id            uuid    primary key,
    feuille_id    uuid    not null references feuille_de_match (id),
    equipe_id     uuid    not null,
    auteur_id     uuid    not null,
    minute        integer not null,
    code_decision text    not null,
    avantage      boolean not null,
    description   text
);

create table sanction (
    id                uuid    primary key,
    feuille_id        uuid    not null references feuille_de_match (id),
    equipe_id         uuid    not null,
    personne_id       uuid    not null,
    code              text    not null,
    faute_id          uuid,
    minute            integer not null,
    motif             text,
    etait_sur_terrain boolean not null,
    annulee           boolean not null
);

create table remplacement (
    id         uuid    primary key,
    feuille_id uuid    not null references feuille_de_match (id),
    equipe_id  uuid    not null,
    sortant_id uuid    not null,
    entrant_id uuid    not null,
    minute     integer not null
);

create table interruption (
    id             uuid        primary key,
    feuille_id     uuid        not null references feuille_de_match (id),
    phase          varchar(20) not null,
    periode        integer     not null,
    minute         integer     not null,
    motif          text        not null,
    duree_secondes integer     not null
);

create table temps_additionnel (
    id         uuid        primary key,
    feuille_id uuid        not null references feuille_de_match (id),
    phase      varchar(20) not null,
    periode    integer     not null,
    minutes    integer     not null
);

create table reserve (
    id              uuid        primary key,
    feuille_id      uuid        not null references feuille_de_match (id),
    type            varchar(40) not null,
    capitaine_id    uuid        not null,
    equipe_id       uuid        not null,
    equipe_visee_id uuid        not null,
    texte           text        not null,
    minute          integer
);

create table revision_video (
    id         uuid        primary key,
    feuille_id uuid        not null references feuille_de_match (id),
    type       varchar(30) not null,
    cible_id   uuid,
    minute     integer     not null,
    decision   varchar(20)
);

-- Projection of reglement-service: full content of each published version, never changed.
create table regles_locales (
    reglement_id uuid    not null,
    version      integer not null,
    contenu      jsonb   not null,
    primary key (reglement_id, version)
);

-- Projections of the platform Players service.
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
