-- Projection of discipline-service: only suspensions still running. A served or cancelled one is deleted.
create table suspension_en_cours (
    suspension_id  uuid primary key,
    competition_id uuid not null,
    personne_id    uuid not null
);
create index suspension_en_cours_par_competition on suspension_en_cours (competition_id);
