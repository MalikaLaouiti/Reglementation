-- Copies of the platform Players data: who to write to.
create table contact (
    personne_id text primary key,       -- player UUID or user id of a coach
    email       text not null
);
create table encadrement (
    entraineur_id text not null,
    equipe_id     uuid not null,
    primary key (entraineur_id, equipe_id)
);

-- Sent log. One row per event, so it also makes the consumer idempotent.
create table notification (
    event_id      uuid        primary key,
    type          text        not null,
    destinataires text        not null,  -- empty: no known contact, nothing was sent
    sujet         text        not null,
    texte         text        not null,
    creee_le      timestamptz not null default now()
);
