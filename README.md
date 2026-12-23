# Architecture audit – Réglementation domain

Dec 19, 2026 · @Miled Mohamed Ameur · Scope: the 7 diagrams in `conception/`

> **Decision of Dec 23, 2026: fewer services.** This replaces the parts of sections A to J that describe a separate
> `score-service` and a `reclamation-service`. Section K is up to date.
>
> - **Score is merged into `arbitrage-service`, inside `FeuilleDeMatch`.** As on a real match sheet, the referee records
>   the goals. This removes the two cycles Arbitrage ⇄ Score (`ProlongationDeclenchee` one way, a goal cancelled after VAR the
>   other way). The invariants "no goal on a finished match" and "a level knockout match goes to the tie-break"
>   become one local transaction. The service keeps its name, database and topic.
> - **`reclamation-service` becomes `discipline-service`:** claims, violations and suspensions. The model corrections
>   are listed in its part of section K.
> - **`FeuilleDeMatch` is not split.** Only the assigned referee writes it, `@Version` handles the rare conflicts, and the
>   "second caution means a sending-off" rule is already explicit in `appliquerSanction`.
> - **`notification-service` stays a separate service.** It shows a pure consumer group that scales on its own.
> - **Kept as designed, because they are already built:** `dateEffet` on each version and the version pinned at the opening
>   of the sheet; the compacted `reglement.evenements.v1` topic; the common envelope (`contracts/envelope.schema.json`);
>   events that carry state; local projections of players, teams and referees.
> - **`RegleRef` removed:** the pinned `VersionReglementRef` already proves which rules applied to a match. A per-rule reference would first need a `regleId` per rule in `ContenuReglement`.
> - **Not adopted:** a schema registry with Avro or Protobuf (JSON Schema and contract tests are enough), event sourcing,
>   and dedicated read models (a `GET` that loads the aggregate is fast enough at this scale).
>
> Every learning goal stays covered: the gateway and load balancing (Arbitrage behind 2 instances), Kafka with
> outbox, idempotence and DLQ, the choreographed saga for an appeal (Arbitrage ⇄ Discipline), the orchestrated
> forfeit saga and XA (both inside Discipline).

## A. Executive summary

The design is a sound DDD decomposition of the **Réglementation** service of a multi-sport competition platform into 4 event-driven microservices over Kafka. The audit found 2 Critical and 9 High issues to fix before coding. The two largest come from the multi-sport scope: sport-specific values are hard-coded as enums, and the score model assumes two teams with additive points.

- **What the system does:** it manages the competition rules (administrative rules, game rules, sanction scale) and the live match sheet kept by the referee (fouls, sanctions, time, reserves, VAR review). It also handles the official score and outcome, including tie-breaks, and post-match claims and disciplinary review.
- **Platform context:** Réglementation is one service of a larger platform that also has Auth, Players, Arbitre (referees), Game categories and Statistique services. It was split into 4 microservices on purpose, to practise microservices, Kafka, API gateway, load balancing, saga, XA and scalability.
- **Designed architecture:** 4 services (Réglement, Arbitrage, Score & Résultat, Réclamation & Discipline) plus a generic Notification consumer. Each service owns its database and publishes to one Kafka topic. Human actors call services over REST. Two external systems (VAR, OCR) sit behind Anti-Corruption Layers.
- **Reliability mechanisms already designed:** transactional outbox, `matchId` partition key, idempotent consumers keyed by `eventId`, one DLQ per topic, choreographed saga for sanction review.
- **Technologies named:** Apache Kafka and REST only. Language, database engine, gateway, load balancing, frontend, deployment and observability are not specified.
- **Starting development:** section K lists the microservices to build, in order, with their APIs, events and acceptance scenarios.
- **Verdict:** domain modeling is above average. Aggregates, value objects, domain events, ACLs and ID-only cross-service references are applied consistently. The weaknesses are the contracts between services, lifecycle states, the multi-sport generality and all non-functional concerns.
- **Scale fit:** the 4-way split is larger than the domain needs, but it is a stated learning requirement, so this audit keeps it. Section E shows where each required pattern fits. XA is the one required pattern that conflicts with Kafka and database-per-service, so section E confines it to one service.

Sections C, D, E and F describe what is designed. Sections G to J are recommendations, and each one cites a diagram file and a component. Section K turns them into the list of microservices to build.

## B. Functional understanding

The system makes the application of competition regulations digital, traceable and contestable, for every sport. Every match pins the exact rule version applied (`VersionReglementRef`, published in `MatchDemarre`), so every foul, sanction, goal and decision of that match is explained by it.

### Business objectives (inferred)

- Apply versioned rules consistently during a match, and prove afterwards which rule version was applied.
- Give the referee one official match sheet (`FeuilleDeMatch`) as the source of truth for in-match facts.
- Produce an official, validated score and outcome, including tie-breaking.
- Let stakeholders contest a sanction or a result within a regulatory deadline, through a documented procedure.
- Notify players, captains, coaches and the administration automatically.

### Scope and platform context

- **Sports:** all sports. The model must cover team and individual sports, matches with two or more participants, and different scoring families: cumulative points (football, basketball, handball), sets (volleyball, tennis), time or distance (athletics, swimming) and judges’ marks (gymnastics). The list of families is this audit’s reading of “all sports”. The first release supports goal scoring only.
- **Platform:** Réglementation is one service of a platform that also has Auth, Players, Arbitre (referees), Game categories and Statistique services. Those services own users, players and teams, referees and their assignments, competitions and categories, and statistics.
- **Learning goal:** the split of Réglementation into 4 microservices is deliberate, to practise microservices, Kafka, API gateway, load balancing, saga, XA and scalability.

### Actors and responsibilities

| Actor | Kind | Seen in | Responsibilities |
| --- | --- | --- | --- |
| Arbitre (referee) | Human, primary | 05, 02 | Signals fouls, applies sanctions, awards points, declares interruptions and added time, records reserves, writes the report, requests VAR, signs the final score, closes the sheet; files an official report against a player or a team |
| Marqueur (scorer, table official) | Human, primary | Not drawn (added) | Records each point the referee awards on the official score. Where a sport has no table officials, the referee or the fourth official holds this role |
| Entraîneur (coach) | Human, primary | 06 | Contests a referee decision (sanction, goal, result), attaches justification |
| Administration | Human, primary | 06 | Investigates the file, renders the decision |
| Capitaine (captain) | Human, secondary | 02 (`Reserve.capitaineId`), 05 | Formulates a reserve, recorded by the referee; files a claim against the opposing team; receives notifications |
| Joueur (player) | Human, secondary | 02, 05 | Target of fouls and sanctions; files a claim against another player; receives notifications |
| Rule author or federation | Human, implied | 01 (`publierVersion()`) | Writes and publishes rules. Not drawn anywhere (missing actor) |
| VAR | External system | 00, 02 | Returns a video review verdict |
| OCR | External system | 00, 04 | Extracts text from scanned documents and photos |
| Platform services (Auth, Players, Arbitre, Game categories) | Systems, upstream | Not drawn | Issue tokens; provide players, teams, referees, assignments, competitions and contacts |
| Statistique | System, downstream | Not drawn | Consumes match and score events |

### Main functionalities by service

- **Réglement:** maintain regulations made of rules (obligation, prohibition, authorisation) with conditions and exceptions; maintain the sanction scale; publish versions. With several sports, it must also define each sport’s match structure, scoring model and sanction catalogue (G-29).
- **Arbitrage:** keep the live match sheet: fouls, sanctions, interruptions, added time, reserves, match report, video review, opening extra time, closing.
- **Score & Résultat:** record and cancel points, validate the score, determine the outcome per participant, trigger the tie-break.
- **Réclamation & Discipline:** file a claim or a review request, attach evidence (with OCR), present a defence, record administrative violations, render a reasoned decision.
- **Notification (generic):** consume all topics and inform the people concerned.

### Documented workflows

1. **Rule publication (05, steps 1–3):** Réglement publishes `RegleDuJeuPubliee`; Arbitrage and Score update a local rule cache.
2. **Foul to sanction (05, steps 4–7):** the referee signals a foul; Arbitrage creates the foul and a PENALITE sanction from the cached rule, publishes two events, and Notification informs player, captain and coach.
3. **Score and extra time (05, steps 8–12):** the referee validates the score; Score finds a draw and publishes `EgaliteConstatee` and `ProlongationDeclenchee`; Arbitrage opens extra time.
4. **Sanction review saga (06):** the coach files a review with a document (OCR if scanned); the administration decides ANNULEE; Arbitrage cancels the sanction and publishes `SanctionAnnulee`; Notification informs everyone.

### Business rules

Documented in the diagrams:

- A rule has one modality, zero or more conditions and zero or more exceptions, each evaluated against a `Contexte` (01).
- Services exchange identifiers and events, never shared objects (00, footer).
- The sanction scale maps a severity to a sanction type and a number of suspension matches (01, `BaremeSanction`).
- Added time is computed from the interruptions (02, `TempsAdditionnel.depuis`).
- A claim has a deadline derived from `RegleAdministrative.delaiReclamation` (01, 04).
- A decision requires an investigated file and a respected deadline (06, step 7).
- Réclamation never modifies a sanction; Arbitrage applies its own cancellation rule (06, note).
- OCR runs only for scanned documents or photos (04, 06).

Decided outside the diagrams:

- Points follow real-life practice: the referee awards a point, the scorer records it on the official score, and the referee signs the final score after the match. VAR can cancel a point, and a protest goes through Réclamation (G-09).
- Who may file a claim, and against what (G-11, G-15):

  | Filer | Target |
  | --- | --- |
  | Joueur | Another player |
  | Capitaine | The opposing team |
  | Entraîneur | A referee decision |
  | Arbitre | A player or a team, through the official report |

  As in real competitions, a player, captain or coach files in their club’s name.

- `matchsSuspension` holds only the total number of matches the rule prescribes. It does not count the matches already served (G-18).
- A foul is signalled first, then the referee decides whether it calls for a sanction. A minor foul may only be signalled, a foul may lead to a warning, and a serious foul may lead to an exclusion. A sanction is never automatic (G-17).
- An ANNULEE decision on a claim against a result has one of three consequences (G-11):
  - **Result invalidated, match replayed:** the official score is annulled and a new match is scheduled.
  - **Score corrected:** the official score does not match the referee’s report, for example a goal credited to the wrong team. The score changes, and the match is not replayed. In real competitions a goal the referee allowed or disallowed cannot be changed after the match, because decisions on facts are final (Law 5). A technical reserve upheld for a misapplied law leads to a replay instead.
  - **Result changed by sporting sanction:** for example the win is awarded to the opponent (unqualified player, forfeit).
- The first release supports one scoring family: goal scoring (G-30).

### Reference: real sports practice

Every business rule follows how competitions are really run. The first release is goal scoring, so the reference is football: the IFAB Laws of the Game, the FIFA Disciplinary Code and the federations’ competition rules (the FFF’s, for example). Values that differ between competitions are parameters of the rule version, never code. These include suspension lengths, the number of cautions that leads to a suspension, the forfeit score, deadlines and the tie-break method.

| Area | Real practice | Consequence for the design |
| --- | --- | --- |
| Team sheet | Before kick-off each club lists its starters, substitutes and captain on the match sheet. The referee checks the licences. Only listed players may take part | `FeuilleDeMatch` holds a `Composition` per team. A foul, sanction or goal can target only a listed player. A team sheet that lists a suspended player is rejected |
| Fouls | A foul gives the opponent a free kick or a penalty kick (Law 12). The referee may play the advantage. Misconduct can also bring a caution (yellow card) or a sending-off (red card). A caution can be shown at the next stoppage | A game decision and a disciplinary sanction are separate facts, and neither is automatic (G-17) |
| Second caution | A second caution in the same match means a sending-off | The sport catalogue holds this rule, and Arbitrage turns a second caution into an exclusion |
| Sending-off | The player leaves and cannot be replaced. A match cannot go on if a team has fewer than 7 players (Law 3) | Arbitrage counts the players on the pitch and publishes `MatchArrete` below the minimum |
| Suspension | A sending-off brings an automatic suspension of at least the next match in the same competition, and the disciplinary committee may add more. Cautions accumulated over several matches also lead to a suspension. Fielding a suspended player loses the match by forfeit | The scale gives the total (`matchsSuspension`). Discipline counts the matches served in that competition (G-18), and Arbitrage checks the team sheet against it |
| Goals | A goal counts when the whole ball crosses the line, as the referee decides. In football the referee and the fourth official record goals; there is no table official | The Marqueur role is held by the referee or the fourth official (G-09). A goal records the team, the player, the minute and its type (normal, penalty, own goal) |
| Referee decisions | Decisions on facts are final (Law 5). The referee may change a decision only before play restarts, or after a VAR review | A goal or sanction can be cancelled during the match only. After the match, a factual decision cannot be contested |
| VAR | VAR is used only for 4 match-changing situations: a goal, a penalty, a direct red card and mistaken identity. The VAR recommends, and the referee makes the final decision. Not every competition uses it | VAR is optional in the rule version. `RevisionVideo` has one of the 4 types, and its outcome is a referee decision (G-14) |
| Draws and tie-breaks | A league match can end as a draw. A knockout match needs a winner: extra time (2 × 15 min), then kicks from the penalty mark, or penalties straight away in some competitions. Penalty kicks in a shoot-out do not count in the match score | A tie-break starts only when the competition format needs a winner (G-05). The shoot-out is recorded apart from the score, for example 2–2, 4–3 on penalties |
| Reserves | Before kick-off, the captain can lodge a reserve on the eligibility of opposing players. During the match, the captain can lodge a technical reserve on how the referee applied a law, at the next stoppage. The referee writes both on the sheet, and the club must confirm them in writing within a short deadline (2 working days at the FFF), or they lapse | Arbitrage records `ReserveFormulee`. A confirmation opens a dossier in Réclamation, and an unconfirmed reserve lapses at the deadline |
| Claims and appeals | A club files the claim, signed by an official. A player, captain or coach acts in the club’s name. A sanction can be appealed to a higher body | The filer’s role and club are recorded. `Decision` becomes 0..\* with `instance`, for the first decision and the appeal |
| Referee report | After the match the referee reports incidents, including ones not dealt with on the pitch. The disciplinary committee decides on them | `RapportDeMatchDepose` opens a disciplinary dossier |
| Forfeit | A team that fields an ineligible or suspended player, fails to show up or causes an abandonment loses by forfeit. The score is set by regulation (3–0 under the FIFA Disciplinary Code) | `ATTRIBUER_RESULTAT` uses the forfeit score from the rule version |
| Abandonment with no team at fault | A match stopped by weather or by events outside the teams’ control is replayed or resumed | `REJOUER_MATCH`. The platform’s Game categories service schedules the new match |
| Standings | A league awards points per result (3, 1, 0 in most competitions) | Out of scope: the platform computes standings from `ResultatDetermine` |

## C. Diagram-by-diagram analysis

The set is 7 single-page drawio files: 1 service decomposition, 4 class diagrams (one per service) and 2 sequence diagrams. There is no use case, component, deployment, state or ER diagram. Issue IDs (G-xx) refer to section G. The draw.io desktop app is not installed on this machine, so the review used the XML (labels, edges, multiplicities, coordinates) and not rendered images.

### 00 – Décomposition en services

- **Purpose:** split the Réglementation domain into 4 bounded contexts and show how they communicate.
- **Content:** 4 service boxes with subdomain type (3 Core, 1 Supporting), domains, aggregate root, “own database”; Kafka bus with one topic per producer; VAR and OCR as external systems behind an ACL; Notification as a generic subdomain consuming all topics; a footer rule saying services share IDs and events only.
- **Strengths:** clear boundaries, one aggregate root per service, explicit data ownership rule, versioned topic names.
- **Weaknesses:** every service is drawn as “publishes / consumes”, so the real dependencies are hidden (Réglement consumes nothing in any other diagram). There is no context map (G-19). The ACL arrows point from VAR and OCR to the services, the opposite of the dependency drawn in 02 and 04 (G-19). The upstream context that owns matches, teams and players is missing (G-02). The title says 4 services, but Notification is a fifth deployable with no database or owner described.

### 01 – Réglement Service (classes)

- **Purpose:** model regulations, rules and the sanction scale.
- **Content:** aggregate root `Reglement` (versionCourante, statut, publierVersion, reglesApplicables) composes 1..\* `Regle` and 0..\* `BaremeSanction`. `Regle` composes 0..\* `Condition` and 0..\* `Exception`, each with an expression evaluated against a `Contexte`. `RegleDuJeu` and `RegleAdministrative` specialise `Regle`. Enums: Modalite, CategorieJeu, DomaineAdmin. Events: RegleDuJeuPubliee, ReglementAdministratifPublie.
- **Strengths:** rich rule model (modality, conditions, exceptions), a clean inheritance split, rules evaluated through behaviour (`estApplicable`), not through data.
- **Weaknesses:** only the current version exists in the model, while every other service references historical versions (G-01). The sanction scale is never published and uses `String` where Arbitrage uses enums (G-07). The expression language is undecided (G-20). `StatutVersion`, `Contexte` and `Duree` are undefined (G-21). The class name `Exception` collides with the Java base class (G-22). The legend mentions `RegleRef`, but `RegleRef` is not drawn in this diagram.

### 02 – Arbitrage Service (classes)

- **Purpose:** model the live match sheet.
- **Content:** aggregate root `FeuilleDeMatch` composes 0..\* each of Interruption, Reserve, RapportDeMatch, Faute, Sanction and RevisionVideo. `Faute` triggers 0..1 `Sanction`. `TempsAdditionnel` is computed from interruptions. `RegleRef` is a VO. `VarGateway` is an ACL. 9 domain events.
- **Strengths:** a single consistency boundary per match, which suits one writer (the referee); intention-revealing methods; ACL for VAR; every fact traceable to a rule.
- **Weaknesses:** `cloturer()` and the VAR verdict publish no event (G-03, G-14). `SanctionAnnulee` has no method on the root (G-14). The closed sheet must still accept an annulment (G-04). The Faute→Sanction multiplicity and the TypeSanction values mix game decisions with discipline (G-17), and all the enums are sport-specific (G-29). The entity `RevisionVideo` depends directly on the gateway (G-13). There are redundant attributes `Sanction.fauteId` and `joueurId` (G-26).

### 03 – Score & Résultat Service (classes)

- **Purpose:** model the official score, the outcome and tie-breaking.
- **Content:** aggregate root `ScoreOfficiel` (PROVISOIRE | VALIDE) composes 0..\* `PointMarque` and 0..2 `ResultatEquipe`. The domain service `DeterminationIssue` determines the outcome from a `RegleRef` and creates a `Prolongation` (PROLONGATION | TIRS\_AU\_BUT). 6 events.
- **Strengths:** a correct use of a domain service for logic that spans points and rules; outcome as a value object; a clear event set.
- **Weaknesses:** no actor or flow records points (G-09). A VALIDE score cannot receive extra-time or shoot-out points (G-05). `Prolongation` belongs to no aggregate, and Arbitrage owns the same concept (G-06). `DeterminationIssue` receives only a reference, not the rule content (G-20). The 0..2 multiplicity, the team id and integer points assume two teams with additive scoring, which does not fit a multi-sport system (G-30).

### 04 – Réclamation & Discipline Service (classes)

- **Purpose:** model claims, reviews, defence, evidence, violations and decisions.
- **Content:** aggregate root `DossierDeReclamation` (DEPOSE | INSTRUIT | CLOS, delaiLimite) composes 0..\* `PieceJustificative`, 0..\* `Defense` and 0..1 `Decision`, and is associated with 0..\* `Violation`. `OcrGateway` is an ACL. Enums: TypeDossier, SensDecision. 6 events.
- **Strengths:** a deadline held as an aggregate invariant; Decision as an immutable value object; OCR isolated behind an ACL.
- **Weaknesses:** `Violation` is outside the aggregate, with no owner (G-12). `cibleId: String` does not say what is contested, which makes downstream consumers guess (G-11). There is no `DecisionRejetee` event although `REJETEE` exists (G-11). The entity calls the OCR gateway (G-13). `deposer()` has no parameters, so there is no factory (G-10).

### 05 – Séquence Kafka : faute, sanction, score, prolongation

- **Purpose:** show the main in-match flow across services.
- **Content:** 6 participants, 12 messages: rule publication and caching, foul and sanction, notification, score validation, draw, extra time.
- **Strengths:** a legend separating REST calls, publication and consumption; topic and partition key shown per message; a note on outbox, idempotency and DLQ.
- **Weaknesses:** rules can change mid-match through the cache, with no version pinned per match (G-16). Step 5 creates the sanction automatically, while class 02 has a separate `appliquerSanction` (G-17). `validerScore(matchId)` does not match `valider(arbitreId)` (G-10). There are no replies or error paths, no activation bars, and lifelines are plain rectangles (G-23).

### 06 – Séquence Kafka : réexamen d’une sanction

- **Purpose:** show the post-match sanction review saga.
- **Content:** 6 participants, 12 messages: review request, document, OCR, `ReclamationDeposee`, decision, `DecisionAnnulee`, sanction annulment, `SanctionAnnulee`, notifications. A note describes the DecisionConfirmee variant and the choreography principle.
- **Strengths:** a correct choreographed saga, with ownership respected (Réclamation never edits a sanction); the variant is documented.
- **Weaknesses:** the dossier goes from filed to decided without `instruire()`, although step 7 requires an investigated file (G-10). Step 9 calls `Sanction.annuler()` directly, bypassing the root (G-04). Réclamation cannot check that the sanction exists or that the deadline holds (G-15). Coach and player are notified twice (G-25). The variant and the OCR condition are notes, not `alt`/`opt` fragments (G-23).

## D. Technology assessment

Only Kafka, REST and the messaging reliability patterns are designed. Everything else below is a recommendation, sized to this system and to the patterns the project must practise. The Java/Spring stack is an assumption drawn from the types used in the class diagrams (`Instant`, `UUID`, `List<T>`).

| Technology | In diagrams | Role in this system | Verdict | Justification and integration | Alternatives and trade-offs |
| --- | --- | --- | --- | --- | --- |
| Apache Kafka | Explicit | Distribute rules, propagate domain events, fan out to Notification and Statistique | Keep | Required. Log retention lets a new consumer rebuild its rule copy by replay. Use a log-compacted rules topic keyed `reglementId:version`. KRaft mode, 1 broker in dev, 3 to practise replication | RabbitMQ: simpler, no replay |
| REST over HTTP/JSON | Explicit | Commands from referee, scorer, coach and administration | Keep | Publish OpenAPI contracts per service. Return 202 or 200 with the aggregate state | GraphQL: not justified, there is no complex read aggregation |
| Transactional outbox | Explicit | Write state and event atomically | Keep | Outbox table in the same DB transaction, polling publisher. This, not XA, is how a service writes to its DB and Kafka together | Debezium CDC: lower latency, much heavier to operate |
| Idempotent consumers and DLQ | Explicit | Survive at-least-once delivery | Keep | `processed_event(eventId)` table per consumer; 3 blocking retries, then the DLQ (retry topics would reorder a match’s events); written replay procedure | None needed |
| Partition key matchId | Explicit | Order events per match; unit of parallelism | Keep | Order holds only inside one topic. The partition count caps the number of consumer instances that work in parallel | None |
| Database per service | Explicit | Data ownership | Keep | Engine unspecified. PostgreSQL fits aggregates with invariants and the outbox in one transaction, and it supports XA | MongoDB: aggregate-as-document, no XA |
| VAR integration | Explicit | Video review verdict | Keep | Protocol unknown. Keep the ACL, add timeout and circuit breaker; model the verdict as an async callback | Synchronous call: blocks the match sheet |
| OCR engine | Explicit | Extract text from scanned evidence | Keep | Provider unknown. Run after filing, asynchronously, so a failure never blocks a claim | Tesseract: local and free. Cloud OCR: better quality, but personal documents leave the system |
| Notification channels | Implied | Inform players, coaches, administration | Add | Start with email; recipients and contacts come from the platform Players service (G-02) | SMS or push: add when a requirement names them |
| Spring Boot and Spring Kafka | Implied | Service runtime | Add | Matches the Java types in the diagrams; first-class Kafka, gateway, load balancer, JTA and security support | .NET, NestJS |
| Platform Auth service | Absent | Authentication and roles | Add | The platform already has one: use its JWTs with roles JOUEUR, CAPITAINE, ARBITRE, MARQUEUR, ENTRAINEUR, ADMINISTRATION, AUTEUR\_REGLEMENT. Gateway and services validate tokens | Keycloak, only if Auth is not an OIDC provider |
| API gateway | Absent | Single entry point for clients | Add | Required practice. Spring Cloud Gateway: routing per service, JWT check, rate limiting, retries | Nginx or Traefik: less Spring integration |
| Load balancer | Absent | Spread requests over 2 or more instances per service | Add | Required practice. Gateway uses Spring Cloud LoadBalancer over service discovery. Instances must be stateless: no in-memory session, rule copy stored in the DB | Traefik or Nginx in Compose; a Kubernetes Service |
| Service discovery (Eureka) | Absent | Let the load balancer find instances | Add | Needed with Spring Cloud LoadBalancer outside Kubernetes | Consul; Kubernetes DNS replaces it |
| XA transactions (JTA) | Absent | Two-phase commit between two databases | Add | Required practice, but only inside one service, between two XA resources (Narayana or Atomikos). Kafka cannot join an XA transaction (G-32) | Outbox and saga for everything cross-service |
| Object storage | Implied | Store evidence files (`PieceJustificative.reference: URI`) | Add | MinIO or S3; store only the URI and a checksum in the DB | Docker volume in dev |
| Event schema contract | Absent | Shared event payload definitions | Add | Statistique and other platform teams consume these events, so they are a public API. JSON Schema with an envelope: eventId, type, version, occurredAt, matchId | Avro and Schema Registry: stronger evolution checks, extra infrastructure |
| Observability | Absent | Diagnose async flows across instances | Add | Structured logs with correlationId and matchId, OpenTelemetry traces through Kafka headers, Prometheus and Grafana, consumer lag alerts | ELK for logs |
| Docker and Docker Compose | Absent | Local and demo deployment | Add | One compose file with profiles; `--scale` to run several instances | Kubernetes with autoscaling: the next step for scalability practice |
| CI pipeline | Absent | Build and test on every push | Add | Unit tests on aggregates; Testcontainers for Kafka and Postgres; event contract tests | Any CI host |
| Frontend | Implied | Screens for referee, scorer, coach, administration | Optional | Probably the platform’s own frontend. The referee and scorer screens need fast input, probably on a tablet | Separate apps per role: more code, no gain |
| Distributed cache (Redis) | Absent | Cache rules | Avoid | Not needed: each service keeps its rule copy in its own DB, fed by Kafka | Add only if measured read load demands it |

## E. Architectural patterns assessment

Recommended: microservices with hexagonal internals, event-driven integration, one choreographed and one orchestrated saga, and horizontal scaling through Kafka partitions and load-balanced instances. XA stays inside one service. Full CQRS and Event Sourcing would add cost without solving any problem the diagrams show.

| Pattern | Status in design | Recommendation | Where it applies | Why, for this system |
| --- | --- | --- | --- | --- |
| Microservices | Designed (00), required | Keep | The 4 Réglementation services inside the platform | A stated learning requirement. Boundaries are clean and ID-only. The cost is 5 deployables and distributed debugging, which is part of the exercise |
| Hexagonal (ports and adapters) | Partly designed (ACLs in 02 and 04) | Apply inside every service | Domain in the centre; ports: repositories, `VarGateway`, `OcrGateway`, `ReglesLocales`, `EventPublisher`; adapters: REST, Kafka, JPA, HTTP clients | The ACLs are already ports. Making the rule copy and publishing ports too keeps aggregates testable without Kafka or a database |
| Layered or Clean | Not stated | Equivalent to hexagonal here | Same as above | Choose one package layout for all services: `domain`, `application`, `infrastructure`, `api` |
| Event-driven architecture | Designed (00, 05, 06) | Keep | Rule distribution, match facts, notifications, statistics, sagas | Consumers (Notification, Statistique, Score, Réclamation) must not block the referee. Events also give the audit trail the domain needs |
| API gateway | Not designed | Add | Platform entry point; routes `/reglement`, `/arbitrage`, `/score`, `/reclamation` | One entry, token check and rate limiting; clients never see the internal split |
| Load balancing and horizontal scaling | Not designed | Add | All 4 services, 2 or more instances each | Instances are stateless. Kafka consumer groups spread partitions over instances; the gateway spreads REST calls |
| Saga by choreography | Designed (06) | Keep and complete | Sanction review | Two steps, two parties. Add the failure event `AnnulationSanctionRefusee` and a timeout alert |
| Saga by orchestration | Not designed | Add one | Forfeit after an administrative violation or an `ATTRIBUER_RESULTAT` decision: an orchestrator in Réclamation & Discipline sends commands to Score (rewrite the result) and Arbitrage (mark the sheet), waits for replies, and compensates on failure | Three or more steps with compensations, where explicit state makes failures visible. It gives practice of both saga styles on real flows |
| XA (two-phase commit) | Not designed, required | Confine to one service | Réclamation & Discipline writes a decision to its operational DB and to a separate legal archive DB in one JTA transaction | XA works only between XA-capable resources in one process. Kafka cannot join it, and 2PC across services couples their availability. Outbox and saga stay the cross-service mechanism (G-32) |
| CQRS | Not designed | Light form only | Local projections: rule copy in Arbitrage, Score and Réclamation; sanction projection in Réclamation; players and assignments from the platform | Each projection is a read model fed by events. No command bus, no separate read database |
| Event Sourcing | Not designed | Avoid | None | The match sheet looks like an event log, but outbox events plus stored state already give the audit trail. Replay, snapshots and upcasting would cost more than they return |

### Scalability rules

- **Partitions:** a match’s events share one partition (key `matchId`), so one instance handles a match in order. Size the partition count to the instances you want to run.
- **Stateless instances:** keep projections in the service’s DB. A rule copy held in memory would force each instance to read the whole rules topic with its own consumer group.
- **Concurrent writers:** REST calls and Kafka consumers both write `FeuilleDeMatch` and `ScoreOfficiel`, so use optimistic locking with a version column.
- **Safe rebalancing:** idempotent consumers make instance restarts and partition moves harmless.
- **Proof:** a k6 or Gatling test with many concurrent matches, watching consumer lag while instances are added.

### Architectural risks

- **Distributed end-of-match:** sheet closure (Arbitrage) and score validation (Score) are independent REST calls with no coordination (G-03).
- **Consistency window:** a coach can file a review before Réclamation has received `SanctionAppliquee` (G-15).
- **Rule drift:** each consumer holds its own rule copy; without per-match version pinning, two services can apply different versions to the same match (G-01, G-16).
- **XA misuse:** a cross-service or Kafka-wide XA design would not work and would hurt availability (G-32).
- **Operational load:** Kafka, 5 services with several instances, 4 databases, a gateway and service discovery are a lot to run. Use Compose profiles to start only what a test needs.

## F. DDD and design patterns assessment

The tactical DDD is mostly correct. Three fixes are needed: give every entity an owning aggregate, keep infrastructure out of entities, and add a context map with a published language for rules.

### Bounded contexts as designed

| Context | Subdomain (designed) | Aggregate root | Entities | Value objects | Domain services | Publishes | Consumes (seen in 05, 06) |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Réglement | Core | Reglement | Regle, RegleDuJeu, RegleAdministrative | BaremeSanction, Condition, Exception | None | RegleDuJeuPubliee, ReglementAdministratifPublie | Nothing |
| Arbitrage | Core | FeuilleDeMatch | Faute, Sanction, Interruption, Reserve, RapportDeMatch, RevisionVideo | TempsAdditionnel, RegleRef | None | 9 events, from FauteSifflee to ProlongationOuverte | Rules, ProlongationDeclenchee, DecisionAnnulee |
| Score & Résultat | Core | ScoreOfficiel | PointMarque, Prolongation (orphan) | ResultatEquipe, RegleRef | DeterminationIssue | 6 events, from PointEnregistre to ResultatDetermine | Rules |
| Réclamation & Discipline | Supporting | DossierDeReclamation | PieceJustificative, Defense, Violation (orphan) | Decision, RegleRef | None | 6 events, from ReclamationDeposee to ViolationConstatee | Not shown |
| Notification | Generic | None | None | None | None | Nothing | All topics |

**Subdomain classification to confirm:** Discipline (violations, decisions, suspensions) is central to a regulation system and is arguably Core. Rule authoring is mostly versioned data entry, while rule evaluation is the Core part. With several sports, Réglement also defines each sport’s match structure, scoring model and sanction catalogue, which makes it clearly Core.

### Recommended context map

- **Réglement → all consumers:** Published Language (versioned rule events with full content, sport profile and sanction scale included). Consumers are Conformists that keep a local copy.
- **Platform Players and Game categories → Réglementation services:** Open Host Service. The 4 services keep local projections of participants, team sheets, competitions and the sport of each category (G-02).
- **Platform Auth → all:** Conformist to its token format and roles.
- **Platform Arbitre service → Arbitrage:** Customer–Supplier. The platform service owns referees, licences and assignments; Arbitrage checks that the referee is assigned to the match (G-31).
- **Arbitrage ↔ Score:** partnership through events. Arbitrage owns time and periods; Score owns points and outcome.
- **Réclamation → Arbitrage, Score:** Customer–Supplier through decision events that carry a typed target, plus orchestrated commands for the forfeit saga.
- **All → Statistique:** Statistique is a downstream Conformist, so event contracts are a public API and need versioning.
- **VAR, OCR → Arbitrage, Réclamation:** Anti-Corruption Layer (designed).

### Aggregate review

- **FeuilleDeMatch:** a correct boundary (one match, one main writer). Kafka consumers also modify it (`ProlongationDeclenchee`, `DecisionAnnulee`), so use optimistic locking with a version column.
- **ScoreOfficiel:** a correct boundary. Add `Prolongation` or a `SeanceTirsAuBut` inside it, or move the extra-time timing to Arbitrage (G-06).
- **DossierDeReclamation:** a correct boundary. Compose `Violation` inside it, or make `DossierDisciplinaire` its own aggregate (G-12).
- **Reglement:** the boundary is right, but versions must be immutable snapshots: `Reglement` 1 → \* `VersionReglement` (G-01).

### Ubiquitous language

The French domain vocabulary is consistent and expressive. Define these terms in a glossary: **Faute** vs **Infraction** (00 says “Infraction (Faute)”) vs **Violation** (administrative infraction); **Réclamation** vs **Réexamen**; **Prolongation** (extra time) vs **Départage** (tie-break).

### Design patterns

| Pattern | Apply where | Why it fits |
| --- | --- | --- |
| Repository | One per aggregate root: `ReglementRepository`, `FeuilleDeMatchRepository`, `ScoreOfficielRepository`, `DossierRepository` | Persistence per consistency boundary; none for inner entities |
| Factory (static method on the root) | `FeuilleDeMatch.ouvrir(matchId, versionReglement)`, `DossierDeReclamation.deposer(matchId, deposant, cible, type, delai)` | Replaces the parameterless `deposer()` and pins the rule version at creation |
| Specification | `Condition`, `Exception`, `Regle.estApplicable(ctx)` | The model already has this shape. Back it with a restricted expression language or named specifications, never free code (G-20) |
| Strategy | `DeterminationIssue` tie-break (PROLONGATION, TIRS\_AU\_BUT); sanction derived from the scale | Multi-sport makes this central: one strategy per scoring model (cumulative points, sets, time or distance, judges’ marks) and per tie-break method, chosen from the rule version (G-29, G-30) |
| Adapter and ACL | `VarGateway`, `OcrGateway`, Kafka and REST adapters | Isolates external models and protocols (designed) |
| Publisher–Subscriber | Domain events → outbox → Kafka → consumers | Decouples Notification and the other services (designed) |
| Transactional outbox and idempotent consumer | Every producer and consumer | At-least-once delivery without lost or duplicated effects (designed) |
| Saga (choreography) | Sanction review; end of match | Cross-service consistency without distributed transactions |
| Circuit breaker, timeout, retry | VAR client; OCR worker; outgoing HTTP | VAR is in the live-match path; a hang must not freeze the sheet |
| Dependency injection | Framework default | Lets ports be swapped in tests |
| State | Lifecycle enums with guarded transitions in each root | An enum and a transition check are enough. The full State pattern (one class per state) is not justified |

**Patterns to avoid here:** Builder (VOs have 2 to 4 fields), Facade (application services already play that role), a generic rule engine such as Drools (unless rule complexity proves it necessary), Event Sourcing, and a full CQRS stack.

## G. Inconsistency and error report

The audit found 32 issues: 2 Critical, 9 High, 14 Medium, 7 Low. The two Critical issues are rule versioning (G-01), which breaks the system’s core promise of traceability, and the missing security model (G-08). G-29 and G-30 come from the multi-sport scope, and G-31 and G-32 from the platform context and the required patterns. Rows are sorted by severity, then by ID. Type separates real contradictions from missing information, design weaknesses, open questions and notation.

| ID | Diagram | Location | Severity | Type | Problem | Explanation | Proposed correction | Impact if not corrected |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| G-01 | 01, 02, 03, 04 | `Reglement.versionCourante`; `Regle` (no version); `RegleRef {regleId, version}` | Critical | Contradiction | `RegleRef` pairs a rule id with a version that belongs to `Reglement`, and only the current version is kept | Consumers reference historical versions that Réglement cannot return, so “which rule was applied” cannot be proven | Add an immutable `VersionReglement` snapshot (numero, statut, dateEffet, sport profile, regles, bareme) under `Reglement`. Redefine `RegleRef {reglementId, version, regleId}`. Forbid editing a published version | Contestation and audit lose their basis; disputes cannot be settled from data |
| G-08 | All | REST calls by Arbitre, Entraîneur, Administration (05, 06) | Critical | Missing information | No authentication, authorisation or actor audit | Anyone reaching the API could validate a score or annul a sanction. Evidence files hold personal data, possibly of minors | Use the platform Auth service’s JWTs with roles (JOUEUR, CAPITAINE, ARBITRE, MARQUEUR, ENTRAINEUR, ADMINISTRATION, AUTEUR\_REGLEMENT); check them at the gateway and in each service; ownership checks (a coach acts only for their team, a captain only against the opposing team, a referee only on an assigned match); actor id on every fact; Kafka ACLs per service; retention policy for evidence | Fraudulent decisions, legal exposure |
| G-02 | 00 | `MatchId`, `JoueurId`, `EquipeId`, `capitaineId`, `deposantId` | High | Missing information | The diagrams do not show how Réglementation gets matches, participants, staff, assignments and contacts from the platform’s Players, Game categories and Arbitre services | Notification cannot find recipients. Réclamation cannot check that the coach belongs to the sanctioned team. Arbitrage cannot check the player is on the team sheet | Consume those services’ events into local projections; use REST lookups only outside the live-match path; agree the event contracts with those services’ owners | Unvalidated data; notifications impossible |
| G-03 | 02, 05 | `FeuilleDeMatch.cloturer()`; 05 step 8 `validerScore` | High | Missing information | Closing the sheet publishes no event, there is no match start event, and score validation is not coordinated with closure | Réclamation needs the end time to compute `delaiLimite`. Score must not validate while the sheet is open or a tie-break is pending | Add `MatchDemarre`, `PeriodeTerminee`, `FeuilleDeMatchCloturee`. Score validates only after `FeuilleDeMatchCloturee`. Draw the end-of-match choreography | Wrong deadlines; score validated before the match ends |
| G-04 | 02, 06 | 06 step 9 `Sanction.annuler()`; no `FeuilleDeMatch.annulerSanction` | High | Contradiction | The consumer calls an inner entity directly, and the sheet is usually closed long before the decision | This bypasses the root’s invariants. Whether a closed sheet can change is undefined | Add `FeuilleDeMatch.annulerSanctionSuiteDecision(sanctionId, decisionRef)`, allowed on a closed sheet only with a decision reference. Alternative: move post-match sanction status to Discipline | Broken invariants; inconsistent sanction state |
| G-05 | 03, 05 | `ScoreOfficiel.statut` PROVISOIRE / VALIDE; 05 steps 8–10 | High | Contradiction | The score is VALIDE when the draw is detected, and extra time starts afterwards | Tie-break points cannot be added to a validated score, and the only tie-break modes are football’s | States EN\_COURS → PHASE\_TERMINEE → VALIDE, with phases defined by the sport’s rule version. Start a tie-break only when the competition format needs a winner (knockout). A league match ends as a draw. Model the tie-break generically (extra time, shoot-out, tie-break game, golden point, replay), chosen by rule. Keep shoot-out goals out of the match score. Validate once at the end | Tie-break points rejected, or a validated score mutated |
| G-06 | 00, 02, 03 | `Prolongation` entity (03) vs `ouvrirProlongation()` and `ProlongationOuverte` (02) | High | Design weakness | Two services own extra time. The Score entity holds `duree` and `demarrer()` (timekeeping) and belongs to no aggregate | Ownership is unclear, and an orphan entity has no repository | Score decides (`ProlongationDeclenchee` carries the tie-break method from the rule). Arbitrage owns timing. Replace the Score entity with a VO `MethodeDepartage` inside `ScoreOfficiel` | Duplicate state that diverges |
| G-07 | 01, 02, 05 | `BaremeSanction` (String fields); events of 01; 05 step 5 | High | Contradiction | The sanction scale is never published and types severity and sanction as `String`, while Arbitrage uses enums `Gravite` and `TypeSanction` | 05 step 5 derives PENALITE from the local cache, but no event carries the scale, and the values have no shared definition | Publish the scale in the version event (`VersionReglementPubliee`), with codes from the sport’s sanction catalogue (G-29) | Arbitrage cannot derive sanctions; mapping errors |
| G-09 | 03, 05 | `enregistrerPoint`, `annulerPoint` | High | Missing information | No actor, REST call or event records a point | Real-life practice is decided: the referee awards a point, a scorer records it on the official score, and the referee signs the final score. VAR can cancel a point; a protest goes to Réclamation | Add the actor Marqueur (role MARQUEUR, held by the referee or fourth official where a sport has no table officials). Marqueur calls `enregistrerPoint` with the referee’s decision reference. `RevisionVideoRendue` with a cancelled point leads Score to `annulerPoint`. The referee validates after `FeuilleDeMatchCloturee`. Draw this sequence | A core flow cannot be built |
| G-29 | 01, 02, 03 | Enums `Gravite`, `TypeSanction`, `CategorieJeu`, `Prolongation.mode`, `Periode` | High | Design weakness | Sport-specific values are hard-coded as enums, although the system targets all sports | Sports differ in periods (halves, quarters, sets, rounds), sanctions (cards, technical fouls, time penalties) and tie-breaks. Each new sport would need code changes in 3 services | Réglement defines a sport profile per rule version: `StructureMatch`, `ModeleScore`, `CatalogueFautes`, `CatalogueSanctions`, `MethodeDepartage`. Other services store catalogue codes, validated against their rule copy. Keep enums only for universal values (statuses) | Every new sport means code changes and redeploys |
| G-30 | 03 | `ResultatEquipe` 0..2; `PointMarque.equipeId`; `valeur: int`; `totalPar(equipeId)` | High | Design weakness | The score model assumes two teams and additive integer points | It cannot represent individual sports, events with more than 2 participants (races), sets (tennis, volleyball), time or distance (athletics) or judges’ marks (gymnastics). The first release is decided: goal scoring only | Build `ParticipantId` (team or athlete) instead of `EquipeId` and `ResultatParticipant` 0..\* with rank and outcome now, because a data model is costly to change later. Implement only goal scoring (`ScoreCumulatif`). Add the scoring Strategy (`ScoreParSets`, `ScoreMesure`, `ScoreNote`) when the second family arrives | The service must be rewritten for the first non-team sport |
| G-10 | 03, 04, 05, 06 | `validerScore(matchId)` vs `valider(arbitreId)`; `demanderReexamen` vs `deposer()`; `joindreJustification` vs `joindrePiece`; 06 skips `instruire()` | Medium | Contradiction | Message names and parameters differ between sequences and classes. Step 7 requires INSTRUIT, but nothing sets it | Developers will implement one version or the other | One name per operation; add `instruire(dossierId)` by Administration in 06; give `deposer` its parameters | Rework, ambiguous API |
| G-11 | 04, 06 | `deposantId`, `cibleId: String`; `DecisionAnnulee`; `SensDecision.REJETEE` | Medium | Design weakness | Decision events do not say who filed or what was contested, REJETEE has no event, and ANNULEE does not say what happens to a contested result | Arbitrage must guess that `DecisionAnnulee` targets a sanction. A claim against a result would also trigger `Sanction.annuler()`. The decided answers (section B) give 4 filer roles and 3 result consequences | VO `Cible {type: JOUEUR, EQUIPE, SANCTION, BUT or RESULTAT; id}` and the filer’s role in every decision event. `deposer` checks the pair: Joueur → JOUEUR, Capitaine → opposing EQUIPE, Entraîneur → SANCTION, BUT or RESULTAT, Arbitre → JOUEUR or EQUIPE (official report). `Decision.consequence` for an annulled result: `REJOUER_MATCH`, `CORRIGER_SCORE` (a recording error only, because factual decisions are final) or `ATTRIBUER_RESULTAT`. One `DecisionRendue` with `sens` replaces `DecisionAnnulee` and the missing `DecisionRejetee` | Wrong compensations; claims from the wrong filer accepted |
| G-12 | 04 | `DossierDeReclamation → Violation` (association 1 → 0..\*) | Medium | Design weakness | `Violation` is an entity outside any aggregate, and `ViolationConstatee` has no consumer or consequence | No repository or lifecycle owner. The effect (forfeit, fine, point deduction) is undefined | Compose `Violation` in the dossier, or create a `DossierDisciplinaire` aggregate. Drive a forfeit through the orchestrated saga of section E | Violations recorded but never enforced |
| G-13 | 02, 04, 06 | `RevisionVideo → VarGateway`; `PieceJustificative → OcrGateway`; 06 step 3 | Medium | Design weakness | Entities depend on gateways, and OCR runs synchronously inside the filing request | Domain code depends on infrastructure, and an OCR outage blocks filing | The application service calls the gateway and passes the result to the aggregate. OCR runs asynchronously after `PieceJointe`. VAR answers through a callback | Fragile filing; domain hard to test |
| G-14 | 02 | Root methods vs events | Medium | Contradiction | `SanctionAnnulee` has no root method. The VAR verdict has no event or root method. `Sanction.confirmer()` matches no state. `cloturer()` has no event | Every state change should go through the root and publish a fact | Add `deciderApresRevision(revisionId, decision)` with `RevisionVideoRendue` (the VAR recommends, the referee decides), the annulment method (G-04), `FeuilleDeMatchCloturee`. Remove `confirmer()` or add a CONFIRMEE state | Consumers miss facts |
| G-15 | 04, 06 | 06 step 1 `demanderReexamen(sanctionId, motif)` | Medium | Missing information | Réclamation has no data to check that the sanction exists, is ACTIVE and concerns the coach’s team, that the filer may contest this target (section B), or that the deadline holds | Invalid files enter the process, and the deadline needs the match end time | Consume `arbitrage.evenements.v1` into a local projection (sanctions, match end). Reject with 404, 409 or 422 | Invalid claims; manual triage |
| G-16 | 02, 03, 05 | 05 steps 1–3; `FeuilleDeMatch.regleRef`; `ScoreOfficiel.regleRef` | Medium | Design weakness | A rule published mid-match silently updates every cache, and one `regleRef` attribute cannot hold every rule applied | Two services may apply different versions to the same match | Pin `versionReglement` in `FeuilleDeMatch.ouvrir()` and publish it in `MatchDemarre`. Each fact keeps its own `RegleRef` | Inconsistent decisions within one match |
| G-17 | 02, 05 | `Faute → Sanction 0..1`; `TypeSanction`; 05 step 5 vs `appliquerSanction(fauteId)` | Medium | Contradiction | PENALITE is a game decision, not a disciplinary sanction, and one foul can lead to both. The sequence makes the sanction automatic, but it is decided that the referee chooses (section B) | Across sports, game decisions (penalty kick, free throw, power play) and disciplinary sanctions (warning, suspension, exclusion) are distinct, and one foul can cause several. A minor foul may only be signalled | Remove the automatic sanction from 05 step 5: `signalerFaute` publishes `FauteSifflee` only, and `appliquerSanction(fauteId)` is a separate referee call. Split `DecisionDeJeu` from `SanctionDisciplinaire`, both from the sport’s catalogue, with 0..\* per foul. The scale may suggest a sanction; the referee decides | The model does not match real refereeing |
| G-18 | 01, 04 | `BaremeSanction.matchsSuspension` | Medium | Missing information | No context tracks or enforces suspensions | It is decided that `matchsSuspension` holds only the total the rule prescribes, so nothing counts the matches served. Player eligibility for the next matches is a key regulation outcome | Discipline owns `Suspension` (joueurId, matchsRestants initialised from `matchsSuspension`), consumes `SanctionAppliquee` and `SanctionAnnulee`, publishes `SuspensionPrononcee` and `SuspensionPurgee` for the platform Players service | Suspended players may play |
| G-19 | 00 | Publish/consume edges; ACL arrows; Notification box | Medium | Design weakness | Every service is drawn as publishing and consuming, the ACL arrows run from VAR and OCR to the services, and Notification is not described | The real dependencies are invisible, and the arrows contradict 02 and 04 | Draw a context map that includes the platform services, with one labelled arrow per real event flow. Reverse the ACL arrows. Describe Notification | New developers get a wrong mental model |
| G-20 | 01, 03, 05 | `Condition.expression: String`; local rule cache; `DeterminationIssue.determiner(points, RegleRef)` | Medium | Missing information | The expression language, the evaluator and the local cache model are undefined | If consumers evaluate expressions, they all need the same engine. A reference alone does not carry the rule content | Choose a restricted expression language (for example JSON-logic) or named specifications. Add the port `ReglesLocales` and a local rule table per consumer | Divergent evaluation; code injection risk with free expressions |
| G-27 | 05, 06 | All REST calls; DLQ note | Medium | Missing information | No error, timeout or rejection path is drawn, and no event envelope or schema is defined | Late claims, VAR timeouts, unknown sanctions, DLQ handling and event version changes are undesigned | `alt` fragments for rejections; envelope (eventId, type, schemaVersion, occurredAt, correlationId, aggregateId); DLQ replay procedure | Unhandled failures in production |
| G-31 | 00 | `Arbitrage Service` vs the platform’s Arbitre service | Medium | Clarification | The platform already has an Arbitre service, and the diagrams do not separate their responsibilities | Referee management (people, licences, assignments) and match officiating (the match sheet) are different contexts with confusingly close names | Keep referees and assignments in the platform service. Rename this one (for example `FeuilleDeMatch Service`). It consumes `ArbitreDesigne` to check who may write the sheet | Duplicated data and unclear ownership across teams |
| G-32 | All | XA requirement (not drawn) | Medium | Design weakness | XA is a required practice pattern, but it conflicts with Kafka and database per service | Kafka cannot join an XA transaction. 2PC across services couples their availability and blocks on the slowest participant | Use XA only inside one service between two XA resources, for example the decision DB and a legal archive DB in Réclamation & Discipline (Narayana or Atomikos). Keep outbox and saga across services. Record the choice in an architecture decision record | A cross-service XA design would fail or hurt availability |
| G-21 | 01, 02, 03, 04 | `StatutVersion`, `Contexte`, `Duree`, `Periode`, `StatutMatch`, id types; inline enums | Low | Missing information | Types are used but never defined, and some enums are inline strings while others are classes | Implementations will differ | Define each as a VO or enum, in one style | Minor rework |
| G-22 | 01 | VO `Exception` | Low | Design weakness | The name collides with `java.lang.Exception` | It causes import confusion in Java | Rename to `ExceptionRegle` or `Derogation` | Readability |
| G-23 | 05, 06 | Lifelines, messages, notes | Low | Notation | Lifelines are rectangles with dashed lines; there are no activation bars or replies; dashed arrows (UML reply notation) mean consumption; variants are notes | UML readers will misread the diagrams | UML lifelines, activation bars, reply arrows, `alt` and `opt` fragments; keep the legend | Review friction |
| G-24 | 00, 02, 04 | `reglement.regles-publiees.v1` vs `*.evenements.v1`; `PieceJointe`; `signalerTempsAdditionnel` vs `TempsAdditionnelAnnonce` | Low | Design weakness | Topic, event and method names are inconsistent | Consistent names make contracts predictable | `<service>.evenements.v1` everywhere; past-tense events (`PieceJointeAjoutee`); matching verbs | Readability |
| G-25 | 06 | Step 12 | Low | Design weakness | Notification consumes both `DecisionAnnulee` and `SanctionAnnulee` and notifies the same people | Recipients get duplicate messages | Notify on one event, or de-duplicate by correlationId | Noise |
| G-26 | 02 | `Sanction.fauteId`, `Sanction.joueurId` | Low | Design weakness | These attributes duplicate the Faute→Sanction association and `Faute.joueurId` | Two sources of truth inside one aggregate | Keep one representation | Minor inconsistency |
| G-28 | 01 | `BaremeSanction.sanctionPour(gravite)` | Low | Design weakness | One scale row answers a lookup across all rows | The method belongs to the collection | Move it to `VersionReglement.sanctionPour(gravite)` or a `Bareme` VO that holds the rows | Minor |

## H. Missing elements

The largest gaps are the multi-sport model, the integration with the platform services, lifecycle state machines, an event catalog and every non-functional decision. Each item below is absent from all 7 diagrams.

### Diagrams to add

- **Use case diagram:** the actors of section B, including the rule author and the scorer, with one use case per root method.
- **Context map:** the 4 services plus the platform’s Auth, Players, Arbitre, Game categories and Statistique services. It replaces the “all ↔ Kafka” view of 00 (G-19).
- **Sport profile class diagram:** structure, scoring model, catalogues and tie-break in Réglement (G-29), and the participant-based score model (G-30).
- **State machines** for `FeuilleDeMatch`, `ScoreOfficiel` (G-05), `DossierDeReclamation` (G-10) and `Sanction` (G-04, G-14).
- **Event catalog:** for each event, the producer, topic, key, payload fields, consumers and schema version (G-27).
- **Deployment diagram:** gateway, load balancer, service discovery, several instances per service, databases, Kafka brokers, object storage.
- **Missing sequences:** rule authoring and publication; point recording by the scorer (G-09); VAR review with timeout; end of match (G-03); the orchestrated forfeit saga (G-12); the XA write in Réclamation & Discipline (G-32); every rejection path (G-27).
- **Persistence model:** tables per service, including outbox, processed events and local projections.

### Components to add

- Integration with the platform’s Players, Game categories and Arbitre services through local projections (G-02, G-31).
- Platform Auth roles, including MARQUEUR (G-08).
- API gateway, load balancer and service discovery (section D).
- Sport profile in Réglement and scoring strategies in Score (G-29, G-30).
- Local projections: rules in Arbitrage, Score and Réclamation; sanctions and match end in Réclamation (G-15, G-20).
- `Suspension` in Discipline (G-18).
- Saga orchestrator for the forfeit flow, and the legal archive store used for XA (section E).
- Object storage for evidence files.
- Notification internals: recipient resolution, channel, preferences, sent log.

### Decisions taken

- **Scope:** all sports. This drives G-29, G-30 and the updated G-05, G-06 and G-17.
- **Architecture:** microservices and Kafka are required. Réglementation is one service of a platform with Auth, Players, Arbitre, Game categories and Statistique services. The 4-way split is deliberate practice of microservices, Kafka, API gateway, load balancing, saga, XA and scalability.
- **Points:** real-life practice. The referee awards, the scorer records, the referee signs the final score, and VAR can cancel a point (G-09).
- **Claims:** who may file against what, and the 3 consequences of an annulled result (section B, G-11).
- **Fouls:** a sanction is the referee’s choice, never automatic (G-17).
- **Suspensions:** `matchsSuspension` is only the total the rule prescribes (G-18).
- **First release scoring:** goal scoring only (G-30).
- **Business reference:** real sports practice, football first (section B). This also settles the appeal level: a sanction can be appealed, so `Decision` becomes 0..\* with `instance`.

### Open questions

- Which events and APIs do the platform’s Players, Game categories, Arbitre and Auth services expose? Is Auth an OIDC provider?
- Which expression language does `Condition.expression` use, and who evaluates it (G-20)?
- Is the VAR integration synchronous or callback-based, and what is its timeout?
- Is a separate legal archive store a real requirement? It decides where XA is practised (G-32).

### Non-functional requirements to state

- Latency target for the referee’s and scorer’s actions during a live match.
- Availability during matches, and offline behaviour if the referee’s device loses network.
- Audit retention period for decisions and evidence, and GDPR handling of personal data.
- Expected load: matches per day, concurrent matches, events per match. These figures size partitions and instances.

## I. Recommended target architecture

Keep the 4 microservices and Kafka. Plug them into the platform’s gateway, Auth, Players, Game categories, Arbitre and Statistique services. Run each service as several stateless instances behind the load balancer, and correct the contracts between services.

**The 4 services plug into the platform gateway, auth and data** (blue = platform services or additions from this audit)

```mermaid
flowchart TB
    FE["Platform frontend<br/>referee, scorer, coach, administration, rule author"]
    AUTH["Auth (platform)<br/>JWT issuer, roles"]
    GW["API gateway and load balancer<br/>routing, JWT check, N instances"]
    REG["Règlement<br/>VersionReglement, profil de sport, barème<br/>own DB, N instances"]
    SCO["Score & Résultat<br/>ScoreOfficiel, stratégies de score, départage<br/>own DB, N instances"]
    ARB["Arbitrage<br/>FeuilleDeMatch, fautes, sanctions, temps<br/>own DB, N instances"]
    REC["Réclamation & Discipline<br/>Dossier, Suspension, saga forfait, XA 2 bases<br/>own DB, N instances"]
    VAR["VAR (external) via ACL"]
    OCR["OCR (external) via ACL"]
    K[["Apache Kafka<br/>one topic per service, key matchId, outbox, idempotent consumers, DLQ, saga command topics"]]
    NOT["Notification<br/>consumes all topics, email first"]
    STAT["Statistique (platform)<br/>consumes score and match events"]
    PD["Platform data services<br/>Players, Game categories, Arbitre (referees)"]

    FE --> AUTH
    FE --> GW
    GW --> REG & SCO & ARB & REC
    ARB --> VAR
    REC --> OCR
    REG & SCO & ARB & REC <-->|publish / consume| K
    K --> NOT
    K --> STAT
    PD --> K

    classDef added fill:#e3eefb,stroke:#2f6fd6,stroke-width:2px;
    class FE,AUTH,GW,STAT,PD added;
```

Humans reach the services only through the gateway, with a role-bearing JWT from the platform Auth service. Services talk to each other only through Kafka events and saga commands, and each keeps local projections of what it needs from the others.

### Component responsibilities and data ownership

| Component | Owns (single source of truth) | Commands (REST) | Publishes | Consumes |
| --- | --- | --- | --- | --- |
| Réglement | `Reglement`, immutable `VersionReglement` with sport profile and sanction scale | Edit draft, publish version | `VersionReglementPubliee` (full rules, profile and scale) | Game categories (sport of each category) |
| Arbitrage | `FeuilleDeMatch`: match facts, time, tie-break timing, VAR requests | `ouvrir`, `signalerFaute`, `appliquerSanction`, interruptions, reserve, report, VAR, `cloturer` | `MatchDemarre`, `FauteSifflee`, `SanctionAppliquee`, `SanctionAnnulee`, `RevisionVideoRendue`, `ProlongationOuverte`, `FeuilleDeMatchCloturee` | Rule versions, players and team sheets, `ArbitreDesigne`, `ProlongationDeclenchee`, `DecisionRendue` targeting a sanction, saga commands |
| Score & Résultat | `ScoreOfficiel`: marks per phase, tie-break, results per participant | `enregistrerPoint` (MARQUEUR), `annulerPoint`, `valider` (ARBITRE) | `PointEnregistre`, `PointAnnule`, `ProlongationDeclenchee` (with method), `ResultatDetermine`, `ScoreValide` | Rule versions, `MatchDemarre`, `RevisionVideoRendue`, `FeuilleDeMatchCloturee`, saga commands |
| Réclamation & Discipline | `DossierDeReclamation`, `Violation`, `Suspension`, sanction projection, forfeit saga state, legal archive (XA) | `deposer`, `joindrePiece`, `presenterDefense`, `instruire`, `rendreDecision` | `ReclamationDeposee`, `DecisionRendue` (sens, typed target), `ViolationConstatee`, `SuspensionPrononcee`, saga commands | Rule versions, `SanctionAppliquee`, `SanctionAnnulee`, `FeuilleDeMatchCloturee`, players, saga replies |
| Notification | Preferences, sent log | Preferences only | Nothing | All topics |
| Platform Players, Game categories, Arbitre | Participants, teams, staff, contacts, competitions, categories, referees, assignments | Their own | Their events, for example `ArbitreDesigne` | Out of scope |
| Platform Statistique | Statistics | Its own | Its own | Score and match events |
| Gateway, load balancer, platform Auth | Routes, instance registry, users and roles | Login | Nothing | Nothing |

### Communication rules

- **REST** carries commands from people, through the gateway and the load balancer, to the one service that owns the aggregate. There is no service-to-service REST in the live-match path.
- **Kafka** carries facts. Every event uses the envelope of G-27. Match-related events, including Réclamation’s, are keyed by `matchId` so each match stays ordered per topic. The rules topic is compacted and keyed by `reglementId:version`.
- **Saga commands** for the orchestrated forfeit flow travel on dedicated command and reply topics, with a correlation id per saga.
- **XA** stays inside Réclamation & Discipline, between its two databases. It never spans services or Kafka.
- **External systems** sit behind ACL ports with timeout, retry and circuit breaker. The VAR verdict arrives by callback, and OCR runs as an asynchronous job.
- **Files** go to object storage. Events carry only the URI and a checksum, never the file content.

### Main interactions (corrected)

1. **Match start:** `FeuilleDeMatch.ouvrir` checks the referee assignment, pins the rule version and publishes `MatchDemarre`.
2. **Foul:** the referee signals the foul and the game decision (free kick or penalty kick), and Arbitrage publishes `FauteSifflee`. The referee then decides whether to apply a sanction (none, warning, exclusion); if so, Arbitrage publishes `SanctionAppliquee`.
3. **Points:** the scorer records each point the referee awards (`enregistrerPoint` with the decision reference). A VAR cancellation arrives as `RevisionVideoRendue` and leads to `annulerPoint`.
4. **End of a phase:** `PeriodeTerminee` leads Score to apply the sport’s scoring strategy. A league match that ends level is a draw. In a knockout match, Score publishes `ProlongationDeclenchee` with the competition’s tie-break method, and Arbitrage runs it.
5. **Closure:** `FeuilleDeMatchCloturee` lets the referee validate the score and starts Réclamation’s deadline.
6. **Review (choreography):** filing is checked against the sanction projection, then the file is investigated and decided. `DecisionRendue` with a SANCTION target and sense ANNULEE makes Arbitrage call `annulerSanctionSuiteDecision`, which publishes `SanctionAnnulee`. Discipline then updates the suspension. If the annulment fails, Arbitrage publishes `AnnulationSanctionRefusee`.
7. **Result decision:** `DecisionRendue` with a RESULTAT target and sense ANNULEE carries its consequence. `CORRIGER_SCORE` makes Score fix a recording error (the score differs from the referee’s report) and publish the corrected result. `REJOUER_MATCH` makes Score annul the result, and the platform’s Game categories service schedules the new match. `ATTRIBUER_RESULTAT` starts the forfeit saga below.
8. **Forfeit (orchestration):** a retained violation or an `ATTRIBUER_RESULTAT` decision starts the orchestrator in Réclamation & Discipline. It commands Score to record a forfeit result and Arbitrage to mark the sheet, and compensates if either refuses. The decision and its archive copy are written in one XA transaction.

The patterns that apply inside each component are listed in section F.

## J. Prioritized action plan

Fix the model first (phase 1), then the contracts between services (phase 2), then build the infrastructure and practise the required patterns (phase 3). Phase 1 changes only diagrams, so it is the cheapest point to correct course.

### Phase 1 – Critical corrections (before any code)

- [x] Record the scope decisions: all sports, microservices and Kafka required, real-life point recording (section H).
- [x] Take real sports practice as the business reference, football first (section B).
- [x] Answer the open points on claims, suspensions, fouls, result decisions and the first scoring family (section B).
- [ ] Design the sport profile in Réglement and the participant-based score model, with goal scoring only (G-29, G-30).
- [ ] Redesign rule versioning: `VersionReglement` snapshots and the new `RegleRef` (G-01). Pin the version per match (G-16).
- [ ] Get the event contracts of the platform’s Players, Game categories, Arbitre and Auth services, and define the local projections (G-02, G-31).
- [ ] Define roles, including MARQUEUR, permissions and ownership checks per operation (G-08).
- [ ] Draw the state machines for `FeuilleDeMatch`, `ScoreOfficiel` with phases and generic tie-break, `DossierDeReclamation` and `Sanction` (G-05, G-10, G-14).
- [ ] Settle tie-break ownership: Score decides, Arbitrage keeps time (G-06).
- [ ] Draw the point-recording sequence with the scorer and the VAR cancellation (G-09).

### Phase 2 – Structural and contract improvements

- [ ] Write the event catalog with the envelope, payloads, keys and consumers, Statistique included (G-07, G-11, G-27).
- [ ] Add the missing events: `MatchDemarre`, `FeuilleDeMatchCloturee`, `RevisionVideoRendue`, `DecisionRejetee` or `DecisionRendue`, `VersionReglementPubliee` with profile and scale (G-03, G-07, G-11, G-14).
- [ ] Route every change through aggregate roots, including the sanction annulment after closure (G-04, G-14).
- [ ] Give `Violation` an owning aggregate, and give `Suspension` an owner and consequences (G-12, G-18).
- [ ] Move gateway calls into application services, and make OCR asynchronous (G-13).
- [ ] Add Réclamation’s sanction projection and the validation rules for filing (G-15).
- [ ] Split game decisions from disciplinary sanctions, both from the sport catalogue (G-17).
- [ ] Redraw 00 as a context map with the platform services, and align names between sequences and classes (G-10, G-19, G-24).

### Phase 3 – Technical elements and pattern practice

- [ ] Pick the stack: Spring Boot, PostgreSQL, Kafka in KRaft mode, platform Auth, MinIO (section D).
- [ ] Build the shared skeleton per service: hexagonal packages, outbox, idempotent consumer, DLQ replay.
- [ ] Put the API gateway in front with JWT checks, and run 2 instances per service behind the load balancer with service discovery. Prove the instances are stateless.
- [ ] Build the orchestrated forfeit saga with its compensations (section E).
- [ ] Practise XA in Réclamation & Discipline between the decision DB and the archive DB, and record why XA does not span services (G-32).
- [ ] Run a scalability test with many concurrent matches, watching consumer lag while instances are added.
- [ ] Create one Docker Compose file with profiles for the whole system.
- [ ] Set up the CI pipeline with aggregate unit tests, Testcontainers integration tests and event contract tests.
- [ ] Add observability: correlationId and matchId in logs, OpenTelemetry traces through Kafka headers, consumer lag alerts.
- [ ] Draw the deployment diagram and the missing sequences with their error paths (section H).

### Phase 4 – Optional optimisations

- [ ] Deploy on Kubernetes with autoscaling to extend the scalability practice.
- [ ] Clean up the notation: UML lifelines, activation bars, `alt` and `opt` fragments (G-23).
- [ ] Apply the low-severity fixes G-21, G-22, G-25, G-26 and G-28.
- [ ] Add more scoring families once goal scoring works.
- [ ] Add SMS or push channels to Notification when a requirement asks for them.

## K. Microservices to start development

This section cuts the target design of sections G to J down to what the first release needs: football goal scoring, with league and knockout formats, following the real practice of section B. Each business service is a Spring Boot application with its own PostgreSQL database and its own Kafka topic. Each one uses the package layout `domain`, `application`, `infrastructure`, `api` (section E).

### Repository layout

```text
reglementation/
├── docker-compose.yml       Kafka (KRaft), PostgreSQL, MinIO, MailHog and every service
├── contracts/               JSON Schemas of the event envelope and of every event (no code)
├── discovery-server/        Eureka
├── api-gateway/             Spring Cloud Gateway: routes, JWT check, load balancing
├── reglement-service/
├── arbitrage-service/       match sheet and score
├── discipline-service/
└── notification-service/
```

### Services at a glance

| # | Service | Port | Database | Publishes on | Aggregates |
| --- | --- | --- | --- | --- | --- |
| 0 | `discovery-server` | 8761 | None | Nothing | None |
| 0 | `api-gateway` | 8080 | None | Nothing | None. Routes `/reglement/**`, `/arbitrage/**`, `/discipline/**` |
| 1 | `reglement-service` | 8081 | `reglement_db` | `reglement.evenements.v1` (compacted, key `reglementId:version`) | `Reglement` |
| 2 | `arbitrage-service` | 8082 | `arbitrage_db` | `arbitrage.evenements.v1` (key `matchId`) | `FeuilleDeMatch` (with the score) |
| 3 | `discipline-service` | 8084 | `discipline_db`, `archive_db` (XA) | `discipline.evenements.v1` (key `matchId`) | `DossierDeReclamation`, `Suspension`, `SagaForfait` |
| 4 | `notification-service` | 8085 | `notification_db` | Nothing | None (sent log) |

Every producer has an `outbox` table, every consumer has a `processed_event` table, and every topic has a `.dlq` topic. Infrastructure in Compose: Kafka 9092, PostgreSQL 5432 (one container, one database per service). Object storage comes with `discipline-service` (step 4), and a mail catcher with `notification-service` (step 5).

### 1. `reglement-service`

- **Responsibility:** write and publish versioned competition regulations. A published version never changes.
- **Model:** `Reglement` 1 → \* `VersionReglement` (numero, statut `BROUILLON` | `PUBLIEE` | `ARCHIVEE`, dateEffet). A version holds:
  - **Match structure:** 2 × 45 min, 11 players, 7 minimum, number of substitutions.
  - **Scoring model:** `BUTS`.
  - **Catalogues:** fouls and game decisions (free kick, penalty kick); sanctions (caution, sending-off, second caution leading to a sending-off).
  - **Sanction scale:** sending-off → 1 match minimum; number of accumulated cautions → 1 match.
  - **Competition format:** `CHAMPIONNAT` (draw allowed) or `COUPE` (extra time 2 × 15 min, then penalties).
  - **Regulation values:** VAR used or not, forfeit score (3–0), claim deadline, reserve confirmation deadline.
  - **Rules:** `Regle` with `Condition` and `Derogation` (G-22).
- **REST (role AUTEUR\_REGLEMENT):** `POST /reglements`; `POST /reglements/{id}/versions`; `PUT /reglements/{id}/versions/{n}` (draft only); `POST /reglements/{id}/versions/{n}/publication`. `GET /reglements/{id}/versions/{n}` is open to every role.
- **Publishes:** `VersionReglementPubliee`, with the full content.
- **Consumes:** competitions from the platform’s Game categories service (sport and format).
- **Done when:** publishing a football version puts its full content on the topic, and editing a published version returns 409.

### 2. `arbitrage-service`

- **Responsibility:** the official match sheet and its score, kept by the referee from the team sheets to the signatures. The score on the closed sheet is the official score.
- **Model:** `FeuilleDeMatch` (statut `PREPAREE` → `EN_COURS` → `TERMINEE` → `CLOTUREE`; rule version pinned at opening) composes:
  - `Composition` per team (starters, substitutes, captain) and `Remplacement`.
  - `Faute`, `DecisionDeJeu` (free kick, penalty kick) and `SanctionDisciplinaire` (`AVERTISSEMENT`, `EXCLUSION`).
  - `Interruption` and `TempsAdditionnel`.
  - `Reserve` (before kick-off or technical), `RevisionVideo` (4 types), `RapportDeMatch` and the signatures.
  - `But` (team credited, scorer, minute, phase, type: normal, penalty, own goal) and `TirAuBut`, kept apart from the match score.
  - Tie-break, from the rule version: a level knockout match goes to extra time and then kicks from the penalty mark. The shoot-out ends when one team cannot catch up, then goes to sudden death.
- **REST:**

  | Call | Role | Effect |
  | --- | --- | --- |
  | `POST /feuilles` | ARBITRE (assigned) | Opens the sheet for a match, pins the rule version |
  | `PUT /feuilles/{id}/compositions/{equipeId}` | ENTRAINEUR | Team sheet; rejected for a suspended or unlicensed player |
  | `POST /feuilles/{id}/coup-envoi` | ARBITRE | `MatchDemarre` |
  | `POST /feuilles/{id}/fautes` | ARBITRE | `FauteSifflee`, with the game decision |
  | `POST /feuilles/{id}/sanctions` | ARBITRE | `SanctionAppliquee`; a second caution adds an exclusion |
  | `POST /feuilles/{id}/remplacements` | ARBITRE | Substitution; refused for a sent-off player |
  | `POST /feuilles/{id}/interruptions`, `/temps-additionnel` | ARBITRE | Time facts |
  | `POST /feuilles/{id}/fin-periode` | ARBITRE | `PeriodeTerminee`; opens extra time or the shoot-out when the knockout match is level |
  | `POST /feuilles/{id}/buts` | ARBITRE | `ButEnregistre`, with the score after it |
  | `POST /feuilles/{id}/buts/{butId}/annulation` | ARBITRE | `ButAnnule` (before the restart) |
  | `POST /feuilles/{id}/tirs-au-but` | ARBITRE | One kick; the match ends when the shoot-out is decided |
  | `POST /feuilles/{id}/reserves` | ARBITRE | Writes down the captain’s reserve: `ReserveFormulee` |
  | `POST /feuilles/{id}/revisions-video`, `/revisions-video/{rid}/decision` | ARBITRE | `RevisionVideoRendue` with the referee’s final decision |
  | `POST /feuilles/{id}/cloture` | ARBITRE | Signatures, `FeuilleDeMatchCloturee` with the official score, the shoot-out and the winner |
  | `POST /feuilles/{id}/rapport` | ARBITRE | `RapportDeMatchDepose` |

- **Also publishes:** `MatchArrete` (fewer than 7 players or abandonment), `SanctionAnnulee`, and `ButAnnule` when VAR overturns a goal.
- **Consumes:** `VersionReglementPubliee`; `ArbitreDesigne` and licences from the platform; `SuspensionPrononcee` and `SuspensionPurgee`; `SanctionAnnuleeParDecision`, `ResultatAnnule` and `ScoreCorrige` from Discipline; saga commands.
- **Done when:** a full match can be kept on the sheet, from the team sheets to closure, and every fact names the rule version applied. Scenarios 1, 2, 3, 4 and 8 below pass.

### 3. `discipline-service`

- **Responsibility:** reserves confirmed by clubs, claims, sanction appeals, referee reports, decisions and suspensions.
- **Model:**
  - `DossierDeReclamation`: type `CONFIRMATION_RESERVE`, `RECLAMATION`, `APPEL_SANCTION` or `RAPPORT_ARBITRE`; statut `DEPOSE` → `INSTRUIT` → `DECIDE` → `CLOS`; filer with role and club; `CibleContestee {type: SANCTION | RESULTAT | BUT, id}` instead of a bare `cibleId`; `delaiLimite`. It composes `PieceJustificative`, `Defense`, `Violation` and `Decision` 0..\* (instance).
  - `Decision`: `verdict` (`IRRECEVABLE`, `NON_FONDEE`, `FONDEE`) is kept apart from its `effet`, which depends on the target: cancel a sanction, cancel a result, correct the score, or forfeit.
  - `Suspension`: player, competition, `matchsPrononces`, `matchsPurges`, and `matchsRestants()` computed from them. In the rule version's sanction scale the field is `matchsSuspensionPrevus`.
  - The applicable sanction scale is the one of the version pinned in `MatchDemarre`, never the latest one: a claim is judged by the rules of its match.
  - **Local projection of the contested facts:** `SanctionAppliquee`, `ButEnregistre` and `FeuilleDeMatchCloturee` are kept locally. An event that arrives before the fact it refers to (topics are not ordered between each other) is retried with a backoff, then sent to the DLQ.
  - **Deadlines:** one `@Scheduled` job lapses reserves and claims that pass their deadline.
  - **Audit:** every command on a dossier writes one append-only `journal_dossier` row (actor, action, before and after) in the same transaction as the change.
  - `SagaForfait`: orchestrator state for a forfeit.
- **REST:**

  | Call | Role | Effect |
  | --- | --- | --- |
  | `POST /dossiers` | JOUEUR, CAPITAINE, ENTRAINEUR, ARBITRE | Filer and target pair checked (section B), deadline checked: `ReclamationDeposee` |
  | `POST /dossiers/{id}/pieces` | Filer | File to MinIO; OCR runs asynchronously |
  | `POST /dossiers/{id}/defenses` | Party concerned | Defence |
  | `POST /dossiers/{id}/instruction` | ADMINISTRATION | `INSTRUIT` |
  | `POST /dossiers/{id}/decision` | ADMINISTRATION | `DecisionRendue`; written to both databases in one XA transaction |
  | `POST /dossiers/{id}/appel` | Filer or party concerned | New instance |
  | `GET /suspensions?joueurId=` | All | Current suspensions |

- **Publishes:** `ReclamationDeposee`, `DecisionRendue` (verdict only), one event per effect: `SanctionAnnuleeParDecision`, `ResultatAnnule`, `ScoreCorrige`; `ViolationConstatee`, `SuspensionPrononcee`, `SuspensionPurgee`, saga commands.
- **Consumes:** `VersionReglementPubliee`; `SanctionAppliquee` and `SanctionAnnulee`; `ButEnregistre` and `ButAnnule`; `ReserveFormulee`; `RapportDeMatchDepose`; `FeuilleDeMatchCloturee` (starts the deadlines, counts the matches served); saga replies.
- **Done when:** scenarios 5, 6, 7 and 10 below pass.

### 4. `notification-service`

- **Responsibility:** tell the people concerned. It consumes every topic, finds recipients and contacts from the platform’s Players service, and sends email (MailHog in dev). It sends one message per `correlationId` (G-25).
- **Done when:** a sent-off player gets exactly one email.

### Build order

1. **Infrastructure:** Compose with Kafka and PostgreSQL; `discovery-server`; `api-gateway` with the JWT check; the event envelope schema in `contracts/`.
2. **`reglement-service`**, with one football version in league and cup formats. Every other service needs it.
3. **`arbitrage-service`:** opening, team sheets, kick-off, fouls, sanctions, goals, tie-break, end of periods, closure. This gives the first end-to-end match.
4. **`discipline-service`:** the sanction appeal (sequence 06), suspensions and reserves, then the forfeit saga and XA.
5. **`notification-service`.**
6. **Scale:** 2 instances per service behind the gateway, then the load test (section E).

Copy the outbox and idempotent-consumer code into each service. Extract a shared library only once 3 services repeat it: Discipline will be the third.

### Acceptance scenarios (real football)

| # | Scenario | Expected result |
| --- | --- | --- |
| 1 | A league match ends 1–1 | `NUL` for both teams, no extra time |
| 2 | A cup match is 2–2 after 90 min and after extra time; penalties 4–3 | The team that won the shoot-out wins. The match score stays 2–2 |
| 3 | A player gets a second caution in the same match | Exclusion; the player cannot be replaced and the team plays with 10 |
| 4 | A team drops below 7 players | `MatchArrete`; Discipline decides the result |
| 5 | A sent-off player is listed on the next team sheet in the same competition | Team sheet rejected. After that match is played, the suspension is purged |
| 6 | A captain lodges a reserve on an ineligible opponent, the club confirms it in time, and it is upheld | The offending team loses by forfeit, with the score from the rule version (3–0) |
| 7 | A reserve is not confirmed by the deadline | The reserve lapses, and no dossier is opened |
| 8 | The referee disallows a goal after a VAR review, before the restart | `ButAnnule`; the score is updated |
| 9 | A coach claims after the match that a goal should not have counted | Rejected: a factual decision is final, unless a technical reserve was lodged |
| 10 | A club appeals a red card and the decision is ANNULEE | `SanctionAnnulee`; the suspension is purged |
