# Réglementation

## Contexte du projet

Réglementation est le domaine d'une plateforme de compétitions sportives qui rend l'application des règlements **numérique, traçable et contestable**. La première version couvre le football.

Le système permet de :

- rédiger et publier des règlements versionnés ;
- tenir la feuille de match officielle : compositions, fautes, sanctions, remplacements, buts, VAR, prolongation et tirs au but ;
- clôturer le match avec un score officiel et signé ;
- contester une sanction ou un résultat, et suivre les suspensions (prévu) ;
- notifier les personnes concernées (prévu).

Chaque match est lié à la version exacte du règlement en vigueur à l'ouverture de sa feuille. On peut donc toujours prouver quelles règles ont été appliquées.

La plateforme fournit l'authentification, les joueurs et les arbitres. Le découpage en microservices est aussi un choix d'apprentissage : Kafka, API gateway, load balancing, sagas et transactions XA.

### Services

| Service | Rôle | Port | État |
| --- | --- | --- | --- |
| `discovery-server` | Annuaire des services | 8761 | Développé |
| `api-gateway` | Point d'entrée unique | 8080 | Développé |
| `reglement-service` | Règlements et versions | 8081 | Développé |
| `arbitrage-service` | Feuille de match et score | 8082 | Développé |
| `discipline-service` | Réclamations, décisions et suspensions | 8084 | Prévu |
| `notification-service` | Emails aux personnes concernées | 8085 | Prévu |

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
    gw -.-> dis[discipline-service<br/>prévu]
    gw <-.->|adresses des services| eur[discovery-server]
    reg --> rdb[(reglement_db)]
    arb --> adb[(arbitrage_db)]
    reg -->|versions publiées| k{{Kafka}}
    k -->|règles, arbitres, joueurs| arb
    arb -->|événements du match| k
    k -.-> dis
    k -.-> notif[notification-service<br/>prévu]
```

### Gateway, Eureka et load balancing

Le client n'appelle que `api-gateway`. Les services s'enregistrent dans Eureka, et la gateway route `/reglement/**` et `/arbitrage/**` vers des adresses `lb://`. Les requêtes sont ainsi réparties entre les instances d'un même service.

La gateway ajoute aussi un `X-Correlation-Id` à chaque requête. Cet identifiant est repris dans les événements Kafka pour suivre une action de bout en bout.

### Kafka

Les services métier ne s'appellent pas entre eux : ils échangent des événements.

| Topic | Producteur | Contenu |
| --- | --- | --- |
| `reglement.evenements.v1` | `reglement-service` | Versions publiées (topic compacté) |
| `arbitrage.evenements.v1` | `arbitrage-service` | Faits du match, avec `matchId` comme clé pour garder leur ordre |

- **Contrats :** chaque événement a un schéma JSON dans `contracts/`, vérifié par des tests.
- **Transactional outbox :** l'événement est enregistré dans la même transaction que la donnée métier, puis envoyé à Kafka par un relais.
- **Consommateur idempotent :** la table `processed_event` évite de traiter deux fois le même événement.
- **Erreurs :** après 3 nouvelles tentatives, le message est placé dans un topic `.dlq`.
- **Copies locales :** `arbitrage-service` conserve les règles, les désignations d'arbitres et les licences reçues. Il peut donc fonctionner même si `reglement-service` est arrêté.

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
foreach ($s in 'discovery-server','api-gateway','reglement-service','arbitrage-service') { Push-Location $s; .\mvnw.cmd -q package -DskipTests; Pop-Location }

docker compose --profile arbitrage up --build -d
```

Ajouter `--scale arbitrage-service=2` pour essayer le load balancing.

Les ports ne sont ouverts que sur la machine locale. Parmi les services, seule la gateway est exposée : <http://127.0.0.1:18080>. Si un port est déjà utilisé, il se change dans `.env` (voir `.env.example`).

### Exemple

Une fois les services lancés, ce script joue un match complet, de la publication du règlement à la clôture de la feuille :

```powershell
powershell -ExecutionPolicy Bypass -File exemples/match.ps1
```
