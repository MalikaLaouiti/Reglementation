# Réglementation

## Contexte du projet

Réglementation est le domaine d'une plateforme de compétitions sportives qui rend l'application des règlements **numérique, traçable et contestable**. La première version couvre le football.

Le système permet de :

- rédiger et publier des règlements versionnés ;
- tenir la feuille de match officielle : compositions, fautes, sanctions, remplacements, buts, VAR, prolongation et tirs au but ;
- clôturer le match avec un score officiel et signé ;
- suivre les suspensions des joueurs ;
- contester une sanction ou un résultat ;
- notifier par email les personnes concernées.

Chaque match est lié à la version exacte du règlement en vigueur à l'ouverture de sa feuille. On peut donc toujours prouver quelles règles ont été appliquées.

La plateforme fournit l'authentification, les joueurs et les arbitres. Le découpage en microservices est aussi un choix d'apprentissage : Kafka, API gateway, load balancing et saga par chorégraphie.

### Services

| Service | Rôle | Port | État |
| --- | --- | --- | --- |
| `discovery-server` | Annuaire des services | 8761 | Développé |
| `api-gateway` | Point d'entrée unique | 8080 | Développé |
| `reglement-service` | Règlements et versions | 8081 | Développé |
| `arbitrage-service` | Feuille de match et score | 8082 | Développé |
| `discipline-service` | Réclamations, décisions et suspensions | 8084 | En cours : suspensions, dossiers |
| `notification-service` | Emails et notifications à l'écran | 8085 | Développé |

## Technologies

| Domaine | Technologie |
| --- | --- |
| Langage et framework | Java 21, Spring Boot 3.5, Maven |
| Microservices | Spring Cloud 2025.0 : Gateway (WebFlux), Netflix Eureka, LoadBalancer |
| Messagerie | Apache Kafka 4.3, Spring Kafka, JSON Schema |
| Données | PostgreSQL 17, Spring Data JPA, JDBC, Flyway |
| Sécurité | Spring Security, OAuth2 Resource Server, JWT |
| Tests | JUnit 5, Testcontainers, Awaitility, validation JSON Schema |
| Exécution | Docker, Docker Compose, Spring Boot Actuator |

## Intégration des technologies dans le projet

```mermaid
flowchart LR
    client[Client] -->|REST + JWT| gw[api-gateway]
    gw --> reg[reglement-service]
    gw --> arb[arbitrage-service]
    gw --> dis[discipline-service]
    gw <-.->|adresses des services| eur[discovery-server]
    reg --> rdb[(reglement_db)]
    arb --> adb[(arbitrage_db)]
    reg -->|versions publiées| k{{Kafka}}
    k -->|règles, arbitres, joueurs| arb
    arb -->|événements du match| k
    k -->|règles et faits du match| dis
    dis -->|suspensions, décisions| k
    k -->|suspensions, décisions| arb
    dis --> ddb[(discipline_db)]
    k -->|suspensions, décisions, contacts| notif[notification-service]
    gw --> notif
    notif --> ndb[(notification_db)]
    notif -->|emails| mail[Mailpit]
```

### Gateway, Eureka et load balancing

Le client n'appelle que `api-gateway`. Les services s'enregistrent dans Eureka, et la gateway route `/reglement/**`, `/arbitrage/**`, `/discipline/**` et `/notification/**` vers des adresses `lb://`. Les requêtes sont ainsi réparties entre les instances d'un même service.

La gateway ajoute aussi un `X-Correlation-Id` à chaque requête. Cet identifiant est repris dans les événements Kafka pour suivre une action de bout en bout.

### Kafka

Les services métier ne s'appellent pas entre eux : ils échangent des événements.

| Topic | Producteur | Contenu |
| --- | --- | --- |
| `reglement.evenements.v1` | `reglement-service` | Versions publiées (topic compacté) |
| `arbitrage.evenements.v1` | `arbitrage-service` | Faits du match, avec `matchId` comme clé pour garder leur ordre |
| `discipline.evenements.v1` | `discipline-service` | Dossiers déposés, décisions, suspensions |

- **Contrats :** chaque événement a un schéma JSON dans `contracts/`, vérifié par des tests.
- **Transactional outbox :** l'événement est enregistré dans la même transaction que la donnée métier, puis envoyé à Kafka par un relais.
- **Consommateur idempotent :** la table `processed_event` évite de traiter deux fois le même événement.
- **Erreurs :** après 3 nouvelles tentatives, le message est placé dans un topic `.dlq`.
- **Copies locales :** `arbitrage-service` conserve les règles, les désignations d'arbitres, les licences et les suspensions reçues. Il peut donc fonctionner même si `reglement-service` est arrêté.

### PostgreSQL, JPA et Flyway

Chaque service a sa propre base et son propre utilisateur : aucun ne lit la base d'un autre. Flyway crée et fait évoluer les tables, et JPA vérifie qu'elles correspondent au code. Un verrou optimiste (`@Version`) protège les règlements et les feuilles de match contre les modifications simultanées.

### Sécurité

Les JWT sont émis par le service Auth de la plateforme (`AUTH_ISSUER_URI`). La gateway refuse les requêtes sans jeton valide. Chaque service vérifie de nouveau le jeton, puis les rôles contenus dans le claim `roles`.

**Pour le moment, le JWT est désactivé dans Docker Compose** par le profil Spring `sans-jwt` : chaque appel est fait par `utilisateur-test`, qui a tous les rôles. Ce profil sert uniquement aux tests locaux. Pour réactiver le JWT, ajouter `SPRING_PROFILES_ACTIVE=` (vide) et un vrai `AUTH_ISSUER_URI` dans `.env`.

### Organisation du code

Les services métier suivent une architecture hexagonale :

| Package | Contenu |
| --- | --- |
| `api` | Contrôleurs REST et gestion des erreurs |
| `application` | Cas d'utilisation et transactions |
| `domain` | Règles métier, événements et ports |
| `infrastructure` | Kafka, persistance et sécurité |

### Docker Compose

Docker Compose lance Kafka, PostgreSQL et les services :

```powershell
copy .env.example .env    # la première fois, puis renseigner les valeurs

# Créer les jars, copiés ensuite dans les images
foreach ($s in 'discovery-server','api-gateway','reglement-service','arbitrage-service','discipline-service','notification-service') { Push-Location $s; .\mvnw.cmd -q package -DskipTests; Pop-Location }

docker compose --profile all up --build -d
```

Ajouter `--scale arbitrage-service=2` pour essayer le load balancing.

Les ports ne sont ouverts que sur la machine locale. Parmi les services, seule la gateway est exposée : <http://127.0.0.1:18080>. Si un port est déjà utilisé, il se change dans `.env` (voir `.env.example`).

### Lancement depuis le terminal (VS Code)

Pour développer, seuls Kafka, PostgreSQL et Kafka UI restent dans Docker. Le script `lancer.ps1` démarre un service avec Maven : il lit les mots de passe dans `.env`, règle les ports et active le profil `sans-jwt`.

```powershell
docker compose --profile all down    # arrêter d'abord les services lancés par Docker
docker compose up -d kafka postgres kafka-ui mailpit
```

Lancer ensuite chaque service dans son propre terminal, dans cet ordre :

```powershell
powershell -ExecutionPolicy Bypass -File lancer.ps1 discovery-server
powershell -ExecutionPolicy Bypass -File lancer.ps1 reglement-service
powershell -ExecutionPolicy Bypass -File lancer.ps1 arbitrage-service
powershell -ExecutionPolicy Bypass -File lancer.ps1 discipline-service
powershell -ExecutionPolicy Bypass -File lancer.ps1 notification-service
powershell -ExecutionPolicy Bypass -File lancer.ps1 api-gateway
```

| Service | Port avec `lancer.ps1` |
| --- | --- |
| `discovery-server` | 8761 |
| `api-gateway` | 18085 |
| `reglement-service` | 18081 |
| `arbitrage-service` | 18082 |
| `discipline-service` | 18084 |
| `notification-service` | 18086 |

Après une modification du code, `Ctrl + C` puis la même commande relance le service.

Kafka UI affiche les topics et les événements publiés : <http://127.0.0.1:18090>.

### Exemple

Une fois les services lancés, ce script joue un match complet, de la publication du règlement à la clôture de la feuille :

```powershell
# Services lancés avec lancer.ps1 (gateway sur 18085)
powershell -ExecutionPolicy Bypass -File exemples/match.ps1

# Services lancés avec Docker Compose (gateway sur 18080)
powershell -ExecutionPolicy Bypass -File exemples/match.ps1 -Url http://127.0.0.1:18080
```

### Arbitre vocal et assistant de la commission

Cette commande prépare un match, avec des joueurs fictifs nommés et numérotés, et ouvre la page de l'arbitre. Avec Docker Compose, ajouter `-Url http://127.0.0.1:18080` :

```powershell
powershell -ExecutionPolicy Bypass -File exemples/match.ps1 -Vocal
```

- **`/arbitre.html`** : l'arbitre dit « carton rouge, domicile numéro 10, 30e minute, pour tacle dangereux ». La page remplit la décision et ne l'envoie qu'après sa confirmation. Ce qui manque est demandé, jamais deviné. La reconnaissance vocale est celle du navigateur : gratuite et sans clé, mais Chrome envoie le son à Google et a besoin d'Internet. Sans micro, écrire la phrase.
- **`/commission.html`** : contester un carton d'un match clôturé, faire analyser le dossier, puis décider. L'assistant ne décide jamais : il donne un avis, noté dans le journal du dossier. Un article cité qui n'existe pas dans le règlement du match est écarté.

Ces pages, comme Swagger, ne s'ouvrent qu'avec le profil `sans-jwt`.

**Activer l'IA (facultatif).** Sans clé, l'assistant applique des règles simples et l'affiche. Avec une clé gratuite (Google Gemini ou Groq), remplir `IA_URL`, `IA_CLE` et `IA_MODELE` dans `.env` (voir `.env.example`), puis relancer `discipline-service`. Le service envoie le motif, les défenses, les faits et les articles, sans identifiant ni nom de joueur ; un nom écrit par un club dans son texte part quand même. Avec une offre gratuite, n'utiliser que des données de test.

Les noms viennent de deux ajouts au contrat supposé du service Joueurs, à confirmer avec la plateforme : `nom` et `numero`, facultatifs, dans `LicenceValidee`, et l'événement `EquipeNommee` (`equipeId`, `nom`).

Tests de la compréhension des phrases : `node --test api-gateway/src/test/js/voix.test.mjs`.

### Tester avec Swagger

La gateway sert une page Swagger qui regroupe les trois services. Cette commande prépare un match et ouvre la page avec ses identifiants déjà remplis :

```powershell
powershell -ExecutionPolicy Bypass -File exemples/match.ps1 -Preparer
```

La page reste accessible sur <http://127.0.0.1:18085/swagger.html> (port 18080 avec Docker Compose, et ajouter `-Url http://127.0.0.1:18080` à la commande) et garde les derniers identifiants.

Pour reprendre un match existant sans relancer le script, cliquer dessus dans la liste **Matchs** : ses identifiants sont remplis, avec un joueur de chaque équipe présent sur le terrain. La liste se filtre par statut.

1. Choisir un service en haut de la page, ouvrir une requête, choisir un exemple, puis **Execute**.
2. Les identifiants créés (sanction, but, dossier…) s'ajoutent au panneau du haut. Cliquer sur **Remplir** pour les utiliser dans le même service ; changer de service les remplit aussi.

La page fonctionne avec le profil `sans-jwt` seulement.

### Tester avec Postman

Toutes les requêtes passent par la gateway : `http://127.0.0.1:18085` avec `lancer.ps1`, ou `http://127.0.0.1:18080` avec Docker Compose. Dans Postman, choisir **Auth > No Auth** et **Body > raw > JSON**.

#### 1. Vérifier que tout tourne

| Méthode | URL |
| --- | --- |
| GET | `http://127.0.0.1:18085/actuator/health` |
| GET | `http://127.0.0.1:8761` (Eureka, seulement avec `lancer.ps1`) |

#### 2. Règlements (`reglement-service`)

| Méthode | URL | Action |
| --- | --- | --- |
| POST | `/reglement/reglements` | Créer un règlement |
| POST | `/reglement/reglements/{id}/versions` | Créer un brouillon |
| PUT | `/reglement/reglements/{id}/versions/1` | Modifier le brouillon |
| POST | `/reglement/reglements/{id}/versions/1/publication` | Publier (sans body) |
| GET | `/reglement/reglements/{id}` | Consulter un règlement |
| GET | `/reglement/reglements/{id}/versions/1` | Consulter une version |

Créer un règlement, puis copier l'`id` de la réponse :

```json
{ "nom": "Ligue U19", "sport": "FOOTBALL" }
```

Créer ou modifier un brouillon :

```json
{
  "dateEffet": "2027-01-01",
  "contenu": {
    "structure": { "nombrePeriodes": 2, "dureePeriodeMinutes": 45, "joueursSurTerrain": 11, "joueursMinimum": 7, "remplacantsInscritsMax": 12, "remplacementsMax": 5, "retourRemplacementAutorise": false },
    "modeleScore": "BUTS",
    "format": "CHAMPIONNAT",
    "departage": { "methode": "AUCUNE", "nombrePeriodesProlongation": 0, "dureePeriodeProlongationMinutes": 0 },
    "decisionsDeJeu": [{ "code": "PENALTY", "libelle": "Penalty" }],
    "sanctions": [{ "code": "AVERTISSEMENT", "libelle": "Carton jaune" }, { "code": "EXCLUSION", "libelle": "Carton rouge" }],
    "avertissementsPourExclusion": 2,
    "bareme": [{ "codeSanction": "EXCLUSION", "motif": "Exclusion", "matchsSuspension": 1 }],
    "cumulAvertissements": { "seuil": 3, "matchsSuspension": 1 },
    "varUtilisee": true,
    "scoreForfait": { "vainqueur": 3, "perdant": 0 },
    "delais": { "confirmationReserveJoursOuvres": 2, "reclamationJoursOuvres": 2, "appelJours": 7 },
    "regles": []
  }
}
```

#### 3. Feuille de match (`arbitrage-service`)

L'arbitre et les licences arrivent par Kafka. Ce script les publie, prépare un match en cours et affiche ses identifiants (ajouter `-Url http://127.0.0.1:18080` avec Docker Compose) :

```powershell
powershell -ExecutionPolicy Bypass -File exemples/match.ps1 -Preparer
```

Créer dans Postman des variables avec les noms affichés (`feuilleId`, `domicileId`, `joueurDomicileId`…). Ces variables servent dans les bodies. Les URL ci-dessous commencent par `http://127.0.0.1:18085/arbitrage/feuilles/ID_FEUILLE`, où `ID_FEUILLE` est à remplacer par le `feuilleId` affiché :

| Méthode | Suite de l'URL | Body |
| --- | --- | --- |
| GET | (rien) | aucun |
| GET | `/inscriptions` | aucun |
| POST | `/buts` | `{"equipeCrediteeId":"{{domicileId}}","buteurId":"{{joueurDomicileId}}","minute":12,"typeBut":"NORMAL"}` |
| POST | `/buts/{butId}/annulation` | `{"motif":"Hors-jeu"}` |
| POST | `/fautes` | `{"equipeId":"{{exterieurId}}","auteurId":"{{joueurExterieurId}}","minute":30,"codeDecision":"PENALTY","avantage":false}` |
| POST | `/sanctions` | `{"equipeId":"{{exterieurId}}","personneId":"{{joueurExterieurId}}","codeSanction":"AVERTISSEMENT","minute":30}` |
| POST | `/temps-additionnel` | `{"minutes":3}` |
| POST | `/fin-periode` | aucun (à appeler 2 fois) |
| POST | `/cloture` | `{"capitaineDomicileId":"{{capitaineDomicileId}}","capitaineExterieurId":"{{capitaineExterieurId}}"}` |
| POST | `/rapport` | `{"texte":"Rien à signaler"}` |

Trouver les matchs en cours, du plus récent au plus ancien (50 au maximum) :

```text
GET http://127.0.0.1:18085/arbitrage/feuilles?statut=EN_COURS
```

Les autres statuts sont `PREPAREE`, `TERMINEE` et `CLOTUREE`.

#### 4. Suspensions (`discipline-service`)

| Méthode | URL | Action |
| --- | --- | --- |
| GET | `/discipline/suspensions?joueurId={joueurId}` | Suspensions en cours d'un joueur |

Une exclusion suspend le joueur tout de suite, selon le barème du règlement. Les avertissements sont additionnés à la clôture de la feuille. Chaque match suivant de l'équipe, dans la même compétition, purge un match ; un match arrêté ne compte pas.

`arbitrage-service` reçoit ces suspensions et refuse (`422`) une composition qui contient une personne suspendue dans la compétition. Pour jouer un match, puis vérifier ce refus au match suivant :

```powershell
powershell -ExecutionPolicy Bypass -File exemples/match.ps1 -Suspension
```

#### 5. Dossiers de réclamation (`discipline-service`)

Un dossier passe par `DEPOSE` → `INSTRUIT` → `DECIDE` → `CLOS`. Il se dépose après la clôture de la feuille et avant la fin du délai fixé par le règlement.

| Méthode | URL | Qui |
| --- | --- | --- |
| POST | `/discipline/dossiers` | Joueur, capitaine, entraîneur |
| POST | `/discipline/dossiers/{id}/defenses` | L'équipe adverse |
| POST | `/discipline/dossiers/{id}/instruction` | Administration |
| POST | `/discipline/dossiers/{id}/decision` | Administration |
| POST | `/discipline/dossiers/{id}/appel` | Le club dont la réclamation est refusée, une fois |
| GET | `/discipline/dossiers/{id}` | Les deux clubs, administration |
| GET | `/discipline/dossiers?statut=DEPOSE` | Administration |
| GET | `/discipline/dossiers/{id}/journal` | Administration |

| Rôle | Peut contester (`cible.type`) |
| --- | --- |
| `JOUEUR` | `JOUEUR` : un joueur adverse |
| `CAPITAINE` | `EQUIPE` : l'équipe adverse ; `RESERVE` : confirmer une réserve |
| `ENTRAINEUR` | `SANCTION` de son équipe, `MATCH`, `RESERVE` |

Le rapport de l'arbitre (`/rapport` sur la feuille) ouvre un dossier tout seul. Un but ne se conteste pas : après le match, les décisions de fait sont définitives.

**Parcours de test complet.** Lancer `match.ps1 -Preparer`, puis envoyer les requêtes dans l'ordre. Dans les URL, remplacer les mots en majuscules :

| À remplacer | Valeur |
| --- | --- |
| `ID_FEUILLE` | `feuilleId`, affiché par le script |
| `ID_JOUEUR_DOMICILE`, `ID_JOUEUR_EXTERIEUR` | `joueurDomicileId`, `joueurExterieurId`, affichés par le script |
| `ID_DOSSIER` | `id` dans la réponse au dépôt du dossier |

Les événements passent par Kafka : si une suspension manque, ou si le dépôt répond `409` juste après la clôture, réessayer après quelques secondes.

**a. Donner un carton rouge à chaque équipe**

```text
POST http://127.0.0.1:18085/arbitrage/feuilles/ID_FEUILLE/sanctions
```

Envoyer ces deux bodies l'un après l'autre, et copier chaque `sanctionId` reçu dans les variables `sanctionDomId` et `sanctionExtId` :

```json
{ "equipeId": "{{domicileId}}", "personneId": "{{joueurDomicileId}}", "codeSanction": "EXCLUSION", "minute": 30 }
```

```json
{ "equipeId": "{{exterieurId}}", "personneId": "{{joueurExterieurId}}", "codeSanction": "EXCLUSION", "minute": 35 }
```

Vérifier la suspension (`matchsRestants` vaut 1) :

```text
GET http://127.0.0.1:18085/discipline/suspensions?joueurId=ID_JOUEUR_DOMICILE
```

**b. Terminer le match** : `fin-periode` 2 fois sans body, puis `cloture`

```text
POST http://127.0.0.1:18085/arbitrage/feuilles/ID_FEUILLE/fin-periode
POST http://127.0.0.1:18085/arbitrage/feuilles/ID_FEUILLE/cloture
```

```json
{ "capitaineDomicileId": "{{capitaineDomicileId}}", "capitaineExterieurId": "{{capitaineExterieurId}}" }
```

**c. Réclamation acceptée**

```text
POST http://127.0.0.1:18085/discipline/dossiers
```

```json
{ "matchId": "{{matchId}}", "role": "ENTRAINEUR", "equipeId": "{{domicileId}}",
  "cible": { "type": "SANCTION", "id": "{{sanctionDomId}}" }, "motif": "Le joueur n'a pas touché l'adversaire" }
```

| POST | Body | Statut |
| --- | --- | --- |
| `http://127.0.0.1:18085/discipline/dossiers/ID_DOSSIER/defenses` | `{"role":"ENTRAINEUR","equipeId":"{{exterieurId}}","texte":"Le contact est réel"}` | `DEPOSE` |
| `http://127.0.0.1:18085/discipline/dossiers/ID_DOSSIER/instruction` | `{"note":"Vidéo et rapport étudiés"}` | `INSTRUIT` |
| `http://127.0.0.1:18085/discipline/dossiers/ID_DOSSIER/decision` | `{"verdict":"FONDEE","effet":"ANNULER_SANCTION","motif":"Contact inexistant"}` | `CLOS` |

La liste des suspensions de `ID_JOUEUR_DOMICILE` est maintenant vide, et `arbitrage-service` marque la sanction annulée sur la feuille (événement `SanctionAnnulee`).

**d. Réclamation refusée, puis appel** : déposer un nouveau dossier comme en c, avec `{{exterieurId}}` et `{{sanctionExtId}}`, et utiliser son `id`

| POST | Body | Statut |
| --- | --- | --- |
| `http://127.0.0.1:18085/discipline/dossiers/ID_DOSSIER/instruction` | `{"note":"Étudié"}` | `INSTRUIT` |
| `http://127.0.0.1:18085/discipline/dossiers/ID_DOSSIER/decision` | `{"verdict":"NON_FONDEE","motif":"Faute confirmée"}` | `DECIDE` |
| `http://127.0.0.1:18085/discipline/dossiers/ID_DOSSIER/appel` | `{"role":"ENTRAINEUR","equipeId":"{{exterieurId}}","texte":"Nous contestons"}` | `DEPOSE`, `instance` 2 |
| `http://127.0.0.1:18085/discipline/dossiers/ID_DOSSIER/instruction` | `{"note":"Réexaminé"}` | `INSTRUIT` |
| `http://127.0.0.1:18085/discipline/dossiers/ID_DOSSIER/decision` | `{"verdict":"NON_FONDEE","motif":"Décision confirmée"}` | `CLOS` |

La suspension de `ID_JOUEUR_EXTERIEUR` est toujours en cours. Le verdict `IRRECEVABLE` se traite comme `NON_FONDEE`.

**e. Vérifier l'historique**

```text
GET http://127.0.0.1:18085/discipline/dossiers/ID_DOSSIER/journal
GET http://127.0.0.1:18085/discipline/dossiers?statut=CLOS
```

Autres effets : `REJOUER_MATCH`, `FORFAIT` (avec `equipeId`), `SUSPENDRE` (avec `equipeId`, `personneId`, `matchsSuspension`). `REJOUER_MATCH` et `FORFAIT` sont publiés dans `DecisionRendue`, mais ne changent pas encore le score.

#### 6. Notifications (`notification-service`)

Ce service lit Kafka et envoie les emails. En local, **Mailpit** les intercepte, et rien ne sort de la machine : <http://127.0.0.1:18025>.

| Événement | Destinataire |
| --- | --- |
| `SuspensionPrononcee` | Le joueur suspendu |
| `SuspensionAnnulee` | Le joueur |
| `DecisionRendue` | Les entraîneurs du club déposant |
| `ReclamationDeposee` | L'administration : nouveau dossier ou appel à traiter |

Un carton rouge donne un seul email, celui de la suspension. L'adresse de l'administration se règle avec `MAIL_ADMINISTRATION`. Les autres adresses viennent de l'événement `ContactMisAJour` du service Joueurs, publié ici par `match.ps1` (contrat à confirmer avec la plateforme). Sans adresse connue, rien n'est envoyé. La table `notification` garde l'historique et évite les doublons.

La page Swagger affiche aussi chaque nouvelle notification dans un **toast**, et l'historique sous la **cloche**. Elle interroge toutes les 3 secondes :

```text
GET http://127.0.0.1:18085/notification/notifications
```

La réponse contient les 50 dernières notifications, de tous les destinataires : la requête est réservée au rôle `ADMINISTRATION`.

#### 7. Erreurs à provoquer

| Action | Réponse attendue |
| --- | --- |
| Donner 2 avertissements au même joueur, puis le faire marquer | `422` : il est exclu |
| Enregistrer un but après la fin du match | `409` |
| Déposer un dossier avant la clôture, ou deux fois sur le même point | `409` |
| Inscrire un joueur suspendu sur une composition | `422` |
| Contester une sanction de l'équipe adverse | `422` |
| Consulter un identifiant inconnu | `404` |
| Créer un règlement sans `nom` | `400` |
