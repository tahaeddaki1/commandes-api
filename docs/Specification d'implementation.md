# Spécification d'implémentation : référence pour le développement

Document opérationnel tiré du `Dossier analyse et conception.md`, qui donne le « pourquoi » de chaque choix. **Ne rien implémenter qui ne figure pas ici.** Si un cas n'est pas couvert, demander avant de coder.

> **Langue du code : français** (classes, méthodes, endpoints, JSON). Seuls les suffixes techniques Spring (`Controller`, `Service`, `Repository`) et les exceptions du framework restent en anglais.

## 1. Stack et configuration
- Java 21, Spring Boot 4.2.0, Maven wrapper (`./mvnw`). Tests : JUnit 6 (fourni par Boot 4.2) et MockMvc.
- Starters : webmvc, data-jpa, validation, et leurs starters de test (`*-test`), séparés par module depuis Boot 4. Dépendance `com.h2database:h2` (runtime).
- H2 en mémoire, avec `spring.jpa.hibernate.ddl-auto=none` : le schéma vient de `schema.sql`, les données de départ de `data.sql`.
- `@EnableScheduling`, porté par `config.PlanificationConfig` : actif par défaut, coupé en test par `commandes.planificateur.actif=false` (voir §6). Un bean `java.time.Clock` en UTC (`Clock.systemUTC()`), remplacé par une horloge fixe ou mutable en test. Les dates (`date_creation`, `dateCreation` en JSON) sont donc en UTC : en heure locale, le changement d'heure fausserait les délais de 15 min et de 24 h (décision du 2026-12-08).
- **Interdit** : `LocalDateTime.now()` ou `Instant.now()` sans passer par la `Clock` injectée.

## 2. Packages
```
api/         CommandeController, GestionnaireErreurs
service/dto/ CreerCommandeRequete, CommandeReponse (records)
service/     CommandeService
domain/      entités JPA, énumérations, CalculateurRemises, CalculateurFraisPort, exceptions métier
repository/  ClientRepository, ProduitRepository, CommandeRepository
scheduler/   PlanificateurExpiration
config/      ClockConfig, PlanificationConfig
```
Dépendances autorisées : api → service → repository. Tous peuvent utiliser domain. **domain ne dépend d'aucun autre package du projet** (les entités portent les annotations JPA ; les calculateurs restent en Java pur, sans Spring ni base de données). Les entités ne sortent jamais de service : api ne manipule que des DTO. Les DTO sont dans `service/dto` (et non dans `api`) : le service les reçoit et les renvoie sans jamais dépendre de `api` (décision du 2026-12-08 ; diagrammes 03 et 04 mis à jour en V3).

## 3. Schéma (schema.sql)
```sql
CREATE TABLE client (
  id_client BIGINT PRIMARY KEY,
  statut_client VARCHAR(10) NOT NULL CHECK (statut_client IN ('STANDARD','PREMIUM','VIP'))
);
CREATE TABLE produit (
  id_produit BIGINT PRIMARY KEY,
  prix_unitaire DECIMAL(10,2) NOT NULL CHECK (prix_unitaire >= 0),
  poids_unitaire DECIMAL(10,3) NOT NULL CHECK (poids_unitaire >= 0),
  stock_disponible INT NOT NULL CHECK (stock_disponible >= 0)
);
CREATE TABLE commande (
  id_commande BIGINT AUTO_INCREMENT PRIMARY KEY,
  date_creation TIMESTAMP NOT NULL,
  statut VARCHAR(10) NOT NULL CHECK (statut IN ('PENDING','CONFIRMED','CANCELLED')),
  zone_livraison VARCHAR(10) NOT NULL CHECK (zone_livraison IN ('FRANCE','EUROPE','MONDE')),
  montant_total DECIMAL(10,2) NOT NULL CHECK (montant_total >= 0),
  version INT NOT NULL DEFAULT 0,
  id_client BIGINT NOT NULL REFERENCES client(id_client)
);
CREATE TABLE ligne_commande (
  id_commande BIGINT NOT NULL REFERENCES commande(id_commande),
  id_produit BIGINT NOT NULL REFERENCES produit(id_produit),
  quantite INT NOT NULL CHECK (quantite > 0),
  prix_unitaire DECIMAL(10,2) NOT NULL,
  poids_unitaire DECIMAL(10,3) NOT NULL,
  PRIMARY KEY (id_commande, id_produit)
);
CREATE INDEX idx_commande_client ON commande(id_client);
CREATE INDEX idx_commande_statut_date ON commande(statut, date_creation);
```
`data.sql` contient au moins un client de chaque statut et quelques produits de poids et de prix variés, dont un avec un stock faible.

## 4. Règles de calcul (domain, Java pur)
Tous les montants sont des `BigDecimal`, avec `setScale(2, RoundingMode.HALF_UP)` après chaque remise.

**CalculateurRemises.calculerMontantRemise(montantProduits, statutClient)**
1. `montantProduits = Σ (quantite × prix_unitaire)`
2. Remise client : STANDARD 0 %, PREMIUM 5 %, VIP 10 %. On obtient `apresRemiseClient`.
3. Si `apresRemiseClient > 100` (strictement) : `apresRemiseClient × 0,95`.
4. `max(résultat, 0)`.

**CalculateurFraisPort.calculerFraisPort(poidsTotalKg, zone, montantRemise)**
- `kg = ceil(poidsTotalKg)` (un kg entamé est facturé comme un kg complet).
- FRANCE : si `montantRemise > 150` (strictement), 0 €. Sinon `max(0, kg − 1) × 2 €`.
- EUROPE : `5 € + kg × 3 €`.
- MONDE : `15 € + kg × 5 €`.

`montant_total = montantRemise + fraisPort`

**Cas de test obligatoires (à compléter) :**

| Cas | Attendu |
|---|---|
| STANDARD, 80 € | 80,00 (aucune remise) |
| PREMIUM, 100 € | 95,00 (95 ≤ 100, pas de 5 % supplémentaire) |
| VIP, 200 € | 200 × 0,9 = 180 > 100, donc 180 × 0,95 = 171,00 |
| STANDARD, 100 € pile | 100,00 (seuil strict) |
| FRANCE, 1,0 kg | 0 € |
| FRANCE, 1,2 kg | ceil → 2 kg, (2 − 1) × 2 = 2 € |
| FRANCE, 3 kg, montant remisé 150,00 | 4 € (150 n'est pas > 150) |
| FRANCE, 3 kg, montant remisé 150,01 | 0 € |
| EUROPE, 2,3 kg | 5 + 3 × 3 = 14 € |
| MONDE, 0,5 kg | 15 + 1 × 5 = 20 € |

## 5. Endpoints

Le fichier `requests.http`, à la racine, contient des exemples exécutables de chaque endpoint, nominaux et d'erreur. Il remplace Swagger (dossier d'analyse et de conception, 2.2).

### 5.1 `POST /api/commandes` : créer une commande
Requête :
```json
{ "clientId": 1, "zoneLivraison": "FRANCE", "lignes": [ { "produitId": 7, "quantite": 2 } ] }
```
Validation `@Valid` (400) : `clientId` non nul, `zoneLivraison` non nulle et connue, `lignes` non vide, `produitId` non nul, `quantite >= 1`.

`CommandeService.creer` est entièrement `@Transactional` :
1. `ClientRepository.findById`, sinon `ClientIntrouvableException` (404).
2. Fusionner les lignes du même produit (somme des quantités).
3. `ProduitRepository.findAllById(ids)` en une seule requête. S'il manque un id : `ProduitIntrouvableException` (404, ids listés dans le message).
4. Calculer le montant des produits, le montant remisé, le poids total, les frais de port et le total (section 4).
5. Pour chaque produit, `reserverStock(id, q)` exécute :
   ```sql
   UPDATE produit SET stock_disponible = stock_disponible - :q WHERE id_produit = :id AND stock_disponible >= :q
   ```
   (`@Modifying`). Si elle renvoie 0 : `StockInsuffisantException` (409, produit concerné). La transaction est annulée en entier.
6. Créer la `Commande` : statut PENDING, `date_creation` = maintenant en UTC (à partir de la `Clock`, voir §1), lignes avec prix et poids copiés du produit. Puis `save`.
7. Réponse 201, `Location: /api/commandes/{id}`, corps `CommandeReponse`.

### 5.2 `GET /api/commandes/{id}` : consulter
`findById`, sinon 404. Réponse 200 avec `CommandeReponse`. Lecture seule (`@Transactional(readOnly = true)`).

### 5.3 `GET /api/clients/{clientId}/commandes` : lister les commandes d'un client
Client inexistant : 404. Sinon 200 avec la liste de `CommandeReponse`, éventuellement vide, triée par `date_creation` décroissante, puis par id décroissant à date égale (ordre stable). Requête `findByClientIdOrderByDateCreationDescIdDesc`, lignes chargées dans la même requête (index `idx_commande_client`).

### 5.4 `POST /api/commandes/{id}/confirmer` : confirmer
`@Transactional(noRollbackFor = ReservationExpireeException.class)` :
1. `findById`, sinon 404.
2. Si `statut != PENDING` : `TransitionInterditeException` (409).
3. Si maintenant en UTC (`CommandeService.maintenantUtc`) `>= date_creation + 15 min` : pour chaque ligne `libererStock`, puis statut CANCELLED, `saveAndFlush`, et `ReservationExpireeException` (409). **La libération est conservée** grâce à `noRollbackFor`.
4. Sinon statut CONFIRMED, `saveAndFlush` : un conflit `@Version` éclate dans la méthode, et non au commit. **Aucune action sur le stock.**
5. Conflit `@Version` (`OptimisticLockingFailureException`) : 409.
6. Réponse 200 avec `CommandeReponse`.

### 5.5 `POST /api/commandes/{id}/annuler` : annuler
`@Transactional` :
1. `findById`, sinon 404.
2. Si le statut n'est ni PENDING ni CONFIRMED : `TransitionInterditeException` (409, « déjà annulée »).
3. Si maintenant en UTC (`CommandeService.maintenantUtc`) `>= date_creation + 24 h` : `DelaiAnnulationDepasseException` (409).
4. Pour chaque ligne, `libererStock(id, q)` exécute :
   ```sql
   UPDATE produit SET stock_disponible = stock_disponible + :q WHERE id_produit = :id
   ```
   Même requête pour PENDING et CONFIRMED.
5. Statut CANCELLED, `saveAndFlush`. Un conflit `@Version` donne 409 et annule tout, stock compris.
6. Réponse 200 avec `CommandeReponse`.

### CommandeReponse : corps des réponses
Les dates sont en UTC, avec le suffixe ISO 8601 `Z` (décision du 2026-12-08) : un client ne peut pas les prendre pour une heure locale.
```json
{ "id": 12, "clientId": 1, "statut": "PENDING", "zoneLivraison": "FRANCE",
  "dateCreation": "2026-12-08T17:00:00Z", "montantTotal": 171.00,
  "lignes": [ { "produitId": 7, "quantite": 2, "prixUnitaire": 100.00, "poidsUnitaire": 0.500 } ] }
```

## 6. Déclencheur temporel
`PlanificateurExpiration` (classe séparée du service), `@Scheduled(fixedDelay = 10000)`. Il ne connaît que `CommandeService` : la définition d'« expirée » et l'heure UTC restent dans le service, comme pour la confirmation (décision du 2026-12-08 : « scheduler appelle service », CLAUDE.md §4). À chaque passage :
1. `CommandeService.idsCommandesExpirees()` : `limite = maintenant UTC − 15 min`, puis `CommandeRepository.findIdsExpirees(PENDING, limite)` : `WHERE statut = 'PENDING' AND date_creation <= :limite` (borne comprise, comme la confirmation).
2. Pour chaque id, `commandeService.expirer(id)` dans un `try`. Un échec n'arrête jamais le passage :
   - `OptimisticLockingFailureException` : la commande a été confirmée ou annulée au même instant. C'est un cas normal, la décision du client l'emporte : `log.info`.
   - Toute autre exception : `log.warn` d'une ligne, trace complète en `debug` (sinon une commande en échec répéterait une trace toutes les 10 s).

`CommandeService.expirer(id)` est `@Transactional` (une transaction par commande) : relire la commande. Si elle n'est plus PENDING ou plus expirée, on ne fait rien. Sinon, `libererStock` pour chaque ligne, statut CANCELLED, `saveAndFlush` (contrôle `@Version` : un conflit annule tout, stock compris).

La planification est active par défaut ; les tests la coupent (`commandes.planificateur.actif=false`, `src/test/resources/config/application.properties`) et appellent `PlanificateurExpiration.executer()` directement. Le diagramme 07 (V3) montre que le déclencheur passe par le service.

## 7. Erreurs : GestionnaireErreurs → ProblemDetail

Code HTTP renvoyé pour chaque exception :

| Exception | HTTP |
|---|---|
| `MethodArgumentNotValidException`, `HttpMessageNotReadableException` (énumération inconnue, JSON invalide) | 400 |
| `ClientIntrouvableException`, `ProduitIntrouvableException`, `CommandeIntrouvableException` | 404 |
| `StockInsuffisantException`, `TransitionInterditeException`, `ReservationExpireeException`, `DelaiAnnulationDepasseException`, `OptimisticLockingFailureException` (dont hérite `ObjectOptimisticLockingFailureException`) | 409 |
| Erreurs standard de Spring MVC : adresse inconnue, méthode non supportée, `Content-Type` non supporté, format de réponse refusé, paramètre de mauvais type | 404 / 405 / 415 / 406 / 400, comme Spring, avec titre et `detail` en français (décision du 2026-12-08 : un 500 ferait croire à une panne alors que la requête est fausse) |
| Toute autre exception | 500, avec un message générique (aucune stack trace exposée) |

Chaque réponse d'erreur contient `status`, `title` et un `detail` lisible (par exemple « Stock insuffisant pour le produit 7 : 2 demandés, 1 disponible »).

## 8. Tests minimum (la fiche exige remises, frais de port, stock, annulation)
- **Unitaires (JUnit pur)** : `CalculateurRemisesTest`, `CalculateurFraisPortTest`, avec les cas du tableau de la section 4.
- **Intégration (`@SpringBootTest` + MockMvc, Clock contrôlable)** :
  - Création OK : 201, stock décrémenté, total correct.
  - Stock insuffisant : 409, et aucun stock modifié (y compris sur les autres lignes).
  - Client ou produit inconnu : 404. Requête invalide : 400.
  - Confirmation dans les 15 min : 200 CONFIRMED. Après 15 min : 409, CANCELLED, stock rendu.
  - Annulation PENDING : stock rendu. Annulation CONFIRMED : stock rendu. Après 24 h : 409. Déjà annulée : 409.
  - Expiration : après 15 min, `expirer` fait passer en CANCELLED et rend le stock. Une commande confirmée n'est pas touchée.
