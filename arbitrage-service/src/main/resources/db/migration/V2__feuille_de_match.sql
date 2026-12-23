create table feuille_de_match (
    id                uuid        primary key,
    match_id          uuid        not null unique,     -- one official sheet per match
    arbitre_id        text        not null,            -- JWT subject of the assigned referee
    reglement_id      uuid        not null,            -- rule version pinned at opening (README G-16)
    version_reglement integer     not null,
    statut            varchar(20) not null,
    ouverte_le        timestamptz not null,
    coup_envoi_a      timestamptz,
    version           bigint      not null             -- optimistic locking
);

-- Projection of the platform Arbitre service: who is assigned to referee which match.
create table designation_arbitre (
    match_id   uuid        primary key,
    arbitre_id text        not null,
    designe_le timestamptz not null
);
