-- Transactional outbox: events are written here in the same transaction as the aggregate,
-- then relayed to Kafka in seq order by a single relay (advisory lock).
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

-- Idempotent consumers: one row per (event, consumer) handled.
create table processed_event (
    event_id     uuid        not null,
    consumer     text        not null,
    processed_at timestamptz not null default now(),
    primary key (event_id, consumer)
);
