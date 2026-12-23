-- Transactional outbox (reglement-service only produces, so no processed_event table).
create table outbox (
    seq          bigserial   not null,
    id           uuid        primary key,
    topic        text        not null,
    message_key  text        not null,
    payload      jsonb       not null,
    created_at   timestamptz not null default now(),
    published_at timestamptz
);
create index outbox_unpublished on outbox (seq) where published_at is null;
