# commandes-api

API REST de gestion de commandes pour une boutique en ligne (test technique Java backend) : création avec réservation du stock pendant 15 minutes, confirmation, annulation sous 24 h, expiration automatique des réservations, remises et frais de port.

Documents d'analyse et de conception : [`docs/`](docs/). La [spécification d'implémentation](docs/Specification%20d'implementation.md) est la référence du code ; le [dossier d'analyse et de conception](docs/Dossier%20analyse%20et%20conception.md) en donne les raisons.

## Lancement

Prérequis : **Java 21**. Maven n'est pas nécessaire (wrapper fourni).

```bash
./mvnw spring-boot:run      # API sur http://localhost:8080 (Windows : .\mvnw.cmd spring-boot:run)
./mvnw test                 # 77 tests (JUnit, MockMvc, H2)
./mvnw test -Dtest=CalculateurRemisesTest   # une seule classe (Classe#methode pour un seul test)
```

La base H2 en mémoire est créée au démarrage (`schema.sql`) et remplie avec les clients et produits ci-dessous (`data.sql`) ; elle est réinitialisée à chaque lancement (les commandes ne sont pas conservées).

| Clients | Statut | Produits | Prix | Poids | Stock |
|---|---|---|---|---|---|
| 1 | STANDARD | 1 | 25,00 € | 0,500 kg | 100 |
| 2 | PREMIUM | 2 | 49,90 € | 1,200 kg | 50 |
| 3 | VIP | 3 | 120,00 € | 3,000 kg | 20 |
| | | 4 | 8,50 € | 0,150 kg | 200 |
| | | 5 | 300,00 € | 12,500 kg | 2 |

### Endpoints

| Méthode et chemin | Rôle | Succès | Erreurs |
|---|---|---|---|
| `POST /api/commandes` | créer, réserver le stock | 201 + `Location` | 400, 404 (client, produit), 409 (stock) |
| `GET /api/commandes/{id}` | consulter | 200 | 404 |
| `GET /api/clients/{clientId}/commandes` | historique d'un client, plus récentes d'abord | 200 | 404 |
| `POST /api/commandes/{id}/confirmer` | confirmer dans les 15 min | 200 | 404, 409 (déjà confirmée ou annulée, réservation expirée) |
| `POST /api/commandes/{id}/annuler` | annuler sous 24 h, rendre le stock | 200 | 404, 409 (déjà annulée, délai dépassé) |

Toutes les erreurs sont des `ProblemDetail` (RFC 9457), sans trace technique, avec un titre en français ; le message est en français pour les erreurs métier et les erreurs HTTP courantes (validation, JSON illisible, adresse inconnue, méthode ou format non supporté).

```bash
curl -i -X POST http://localhost:8080/api/commandes -H "Content-Type: application/json" \
  -d '{"clientId":3,"zoneLivraison":"FRANCE","lignes":[{"produitId":3,"quantite":2}]}'
# 201 : VIP 240 € → 216 € (−10 %) → 205,20 € (−5 % au-delà de 100 €), livraison France offerte au-delà de 150 €
curl -X POST http://localhost:8080/api/commandes/1/confirmer
curl -X POST http://localhost:8080/api/commandes/1/annuler
```

Le fichier [`requests.http`](requests.http) contient 17 requêtes (cas nominaux et erreurs), avec le résultat attendu de chacune. Il s'exécute dans IntelliJ IDEA ou VS Code (extension REST Client), dans l'ordre, sur une base fraîche.

**Postman** : importer [`postman/commandes-api.postman_collection.json`](postman/commandes-api.postman_collection.json), application lancée, puis *Run collection*. Ce sont les mêmes 17 requêtes, dans le même ordre ; chacune vérifie son code HTTP (31 assertions au total, montants des créations compris). Les ids des commandes créées sont mémorisés dans les variables de la collection : elle se rejoue sans redémarrer l'application. L'adresse se change dans la variable `base`.

## Choix techniques

**Architecture en couches** `api → service → repository`, plus `domain`, `scheduler` et `config`. Une architecture hexagonale aurait été trop lourde pour 5 endpoints (la fiche préfère « un code clair, testé et dont vous comprenez les choix, plutôt qu'une solution trop ambitieuse »).
- `domain` ne dépend d'aucun autre package du projet. Les entités portent les annotations JPA (compromis assumé : pas de double modèle). Les calculateurs de remises et de frais de port sont en Java pur, testés en JUnit simple.
- Les entités ne sortent jamais du service : l'API ne manipule que des DTO (`record`, mapping manuel), rangés dans `service/dto` pour que le service ne dépende pas de l'API.
- Un seul `GestionnaireErreurs` (`@RestControllerAdvice`) traduit les exceptions métier en 404 / 409 et garde les codes 4xx des erreurs standard de Spring MVC.

**Stock et concurrence**
- Pas d'entité « réservation » : un seul compteur `stock_disponible`, réservé par `UPDATE … SET stock_disponible = stock_disponible - q WHERE stock_disponible >= q`. Deux commandes simultanées ne peuvent pas vendre le même article ; les produits sont réservés et rendus dans l'ordre de leur id (pas d'interblocage).
- Prix et poids sont copiés du produit vers la ligne de commande : une commande ne change pas si le catalogue change.
- `@Version` sur la commande : une confirmation, une annulation et une expiration simultanées ne peuvent pas rendre le stock deux fois. Le conflit donne 409 et annule toute l'opération (`saveAndFlush` le fait éclater dans la méthode, pas au commit).
- Confirmation hors délai : la commande est annulée, le stock rendu, et la réponse est 409. `noRollbackFor` conserve l'annulation malgré l'exception.

**Temps**
- Une `java.time.Clock` injectée, en **UTC** : les tests avancent l'horloge (15 min, 24 h) au lieu d'attendre. En heure locale, le changement d'heure aurait faussé les délais d'une heure deux nuits par an.
- Les dates sortent en JSON avec le suffixe `Z` (`"2026-12-08T17:00:00Z"`), pour qu'un client ne les prenne pas pour une heure locale.

**Expiration automatique** : `PlanificateurExpiration` passe toutes les 10 s (`fixedDelay`), demande au service les commandes en attente depuis 15 min ou plus, et les expire une par une, chacune dans sa propre transaction : une erreur sur l'une n'empêche pas les autres. Ce passage toutes les 10 s est un raccourci accepté : simple et suffisant pour ce volume.

**Tests** (77) : les 10 cas de calcul de la spécification et leurs bornes, chaque endpoint en `@SpringBootTest` + MockMvc (nominal et erreurs), les délais aux bornes exactes (14:59 / 15:00, 23:59:59 / 24 h), et des scénarios de concurrence rejoués sur la vraie base (lecture périmée → conflit, stock jamais rendu deux fois). Plusieurs erreurs ont été introduites volontairement pour vérifier que les tests les détectent (`>=` au lieu de `>`, `noRollbackFor` retiré, `@Version` retiré, délai modifié).

**Stack** : Java 21, Spring Boot 4.2.0 (Spring Framework 7, Hibernate 7, Jackson 3), H2, JUnit 6 et MockMvc. Pas de Lombok ni de MapStruct.

### De H2 à PostgreSQL

H2 permet de lancer l'API en une commande, sans rien installer. Pour passer à PostgreSQL :
1. Remplacer la dépendance `h2` par le pilote `org.postgresql:postgresql` et renseigner `spring.datasource.url`, `username`, `password` (variables d'environnement, pas en dur).
2. Remplacer `schema.sql` / `data.sql` par des migrations versionnées (Flyway) : Spring Boot n'exécute ces scripts que pour une base embarquée. Seul `AUTO_INCREMENT` est à réécrire (`GENERATED BY DEFAULT AS IDENTITY`) ; le reste du schéma est du SQL standard, index compris.
3. Tester sur un vrai PostgreSQL (Testcontainers) : les tests de concurrence reposent sur le comportement des verrous, qui diffère entre bases.
4. Avec plusieurs instances, chacune lancerait le déclencheur. Le résultat resterait juste (UPDATE conditionnel et `@Version`), mais le travail serait fait en double : un verrou partagé (ShedLock) ou un `SELECT … FOR UPDATE SKIP LOCKED` le répartirait.

## Points corrigés par rapport à l'IA

Chaque point ci-dessous est une proposition de l'IA relevée, puis corrigée ou tranchée. Les conversations (section suivante) montrent chacun en contexte.

**Analyse et conception**

| # | Proposition de l'IA | Correction |
|---|---|---|
| 1 | Intégrer deux règles présentes seulement dans le calque texte du PDF (remise de 20 %, réservation de 30 min pour les VIP). | Retirées après vérification du rendu visible : seul celui-ci compte. |
| 2 | Vérifier le stock avant de le réserver. | Risque de vendre deux fois le même article : réservation par une seule opération atomique. |
| 3 | « Transaction » dans l'analyse. | « Opération atomique » : la technique est fixée en conception. |
| 4 | Produit inconnu absent de l'activité « créer une commande ». | Découvert en dessinant la séquence, ajouté (404). |
| 5 | Exception levée dans la transaction de confirmation expirée. | Elle aurait annulé la libération du stock : `noRollbackFor`. |
| 6 | Un ou deux diagrammes de séquence. | Les 4 flux qui modifient des données, pour ne rien laisser d'implicite. |

**Développement**

| # | Proposition de l'IA | Correction | Relevé par |
|---|---|---|---|
| 7 | « `domain` ne dépend de rien », alors que les entités JPA y sont. | Règle précisée : aucun autre package du projet. | IA, validé par le candidat |
| 8 | Conventions de versions précédentes : Spring Boot 3 (starter `web`, packages de test, Jackson 2) et JUnit 5 dans le dossier. | Vérifié dans les jars de Boot 4.2 : `spring-boot-starter-webmvc`, starters `*-test`, `tools.jackson`, JUnit 6 ; documentation mise à jour. | vérification |
| 9 | DTO dans `api`, alors que la séquence 04 fait recevoir et renvoyer des DTO par le service. | Contradiction de la conception : DTO dans `service/dto`. | IA, tranché par le candidat |
| 10 | Horloge en heure locale (`Clock.systemDefaultZone()`, spécification d'origine). | Délais faux au changement d'heure : horloge en UTC. | revue de code, tranché par le candidat |
| 11 | Dates en UTC renvoyées sans fuseau. | Suffixe `Z`, puis heure toujours calculée en UTC (sinon un `Z` pouvait être faux avec une horloge dans un autre fuseau). | IA et revue, tranché par le candidat |
| 12 | Déclencheur appelant directement le repository (spécification §6, séquence 07). | Contournait la règle « scheduler → service » : il passe par le service. | IA, tranché par le candidat |
| 13 | « Toute autre exception → 500 » (spécification §7). | Une méthode ou un format non supporté n'est pas une panne : codes 4xx de Spring gardés, messages traduits. | IA, validé par le candidat |
| 14 | Base H2 au nom fixe, partagée entre contextes de test. | Une base par contexte. | revue de code |
| 15 | Date de création renvoyée avec 7 décimales, relue avec 6. | Tronquée à la microseconde (précision de la colonne). | essai `curl` |
| 16 | Conflit de version découvert seulement au commit ; stock rendu dans un ordre quelconque. | `saveAndFlush` et ordre par id, avec un test de concurrence par cas. | revue de code |
| 17 | Tests faibles : faux test d'arrondi, tri instable à date égale, débordement d'entier en fusionnant les lignes, messages trompeurs. | Corrigés, chacun avec un test qui échouait avant. | revue de code |
| 18 | Contrôles `curl` sur une ancienne instance restée active ; hooks qui laissaient passer des cas (Java écrit par le shell, chemins accentués, commit sur `main` en deux commandes). | Contrôle refait, arrêt par le port 8080 ; hooks corrigés. | IA (auto-vérification) et revue |
| 19 | Exposer le statut du client dans la réponse (la fiche décrit une commande avec « un client (identifiant + statut) »). | Refusé : la réponse ne porte que `clientId`, pour ne pas exposer le client dans la commande. Le statut reste en base et sert au calcul des remises. | candidat |

**Méthode imposée par le candidat** : challenger chaque proposition, une étape validée à la fois, une branche par fonctionnalité, et aucune fonctionnalité rendue sans tests écrits d'abord, essai réel, revue de code et compte rendu avec preuves (voir `CLAUDE.md`).

## Conversations avec l'IA

L'intégralité des échanges avec l'IA (livrable 3), dans l'ordre du projet :

| Phase | Outil | Conversation |
|---|---|---|
| Analyse initiale et diagramme 01 | ChatGPT | [conversation partagée](https://chatgpt.com/share/6b182dc7-2d24-83ed-af20-1d8aaf94fbce) |
| Analyse et conception (diagrammes 02 à 05, Merise, architecture, séquences) | Claude | [`docs/conversations/claude-analyse-conception.md`](docs/conversations/claude-analyse-conception.md) |
| Développement (de `/init` à l'export, lots 1 à 4, Postman) | Claude Code | [`docs/conversations/claude-code-developpement.md`](docs/conversations/claude-code-developpement.md) |

## Limites connues

- Pas de Swagger (compatibilité avec Spring Boot 4.2 non vérifiée) : `requests.http` en tient lieu, comme prévu par le dossier de conception (2.2).
- Maven signale que Mockito s'attache lui-même au lancement des tests : sans effet en Java 21, à traiter avant une version de Java qui l'interdira.
