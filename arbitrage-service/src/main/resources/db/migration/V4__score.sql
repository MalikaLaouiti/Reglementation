-- Score merged into the match sheet: one consistency boundary per match, no tie-break round trip.
alter table feuille_de_match drop column en_attente_departage;

create table but (
    id                 uuid        primary key,
    feuille_id         uuid        not null references feuille_de_match (id),
    equipe_creditee_id uuid        not null,
    buteur_id          uuid        not null,
    minute             integer     not null,
    type               varchar(20) not null,
    phase              varchar(20) not null,
    annule             boolean     not null
);

create table tir_au_but (
    id         uuid    primary key,
    feuille_id uuid    not null references feuille_de_match (id),
    equipe_id  uuid    not null,
    tireur_id  uuid    not null,
    ordre      integer not null,
    reussi     boolean not null
);
