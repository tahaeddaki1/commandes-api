# Dossier d'analyse et de conception : service de gestion de commandes

**Statut : analyse et conception terminées et validées (08/12/2026).**
**Référence unique : la fiche « Test technique – Développeur Java Backend ».** Chaque choix cite la règle de la fiche dont il découle, ou est marqué **hypothèse validée** ou **raccourci**.
Pour le développement, la référence opérationnelle est `Specification d'implementation.md`.

## Diagrammes d'analyse et de conception

Les fichiers sont dans `docs/`. Dans la suite, les diagrammes d'analyse sont cités D01 (cas d'utilisation) à D05.

| Phase | Livrable | Fichier |
|---|---|---|
| Analyse | Cas d'utilisation | `diagramme de cas d'utilisation.png` |
| Analyse | Activité : créer une commande (V5) | `diagramme 02 - activite creer une commande.png` |
| Analyse | Activité : confirmer une commande | `diagramme 03 - activite confirmer une commande.png` |
| Analyse | Activité : annuler une commande | `diagramme 04 - activite annuler une commande.png` |
| Analyse | Activité : libérer les réservations expirées | `diagramme 05 - activite liberer reservations expirees.png` |
| Conception | MCD (Merise) | `conception 01 - MCD.png` |
| Conception | MLD | `conception 02 - MLD.png` |
| Conception | Architecture | `conception 03 - architecture.png` |
| Conception | Séquence : création | `conception 04 - sequence creer une commande.png` |
| Conception | Séquence : confirmation | `conception 05 - sequence confirmer une commande.png` |
| Conception | Séquence : annulation | `conception 06 - sequence annuler une commande.png` |
| Conception | Séquence : expiration | `conception 07 - sequence liberer reservations expirees.png` |

---

# PARTIE 1 : ANALYSE

## 1.1 Périmètre et exclusions

| Choix | Justification |
|---|---|
| Les deux règles cachées du PDF sont **exclues** : remise de 20 % au-dessus de 150 €, et réservation de 30 min pour les VIP. | Elles sont absentes du rendu visible et n'existent que dans le calque texte invisible. ChatGPT les avait intégrées (point corrigé n° 1, partie 3). |
| La réservation dure 15 min pour tous les clients. | « le stock des produits est réservé pendant 15 minutes ». |
| Pas d'administrateur, pas de CRUD des clients ni des produits. Les données sont chargées au démarrage. | La fiche ne demande que 5 fonctionnalités, toutes sur les commandes. |
| Le client et les produits doivent exister (sinon 404). | Le statut du client sert aux remises. Le prix et le poids viennent du produit. |
| Pas d'authentification ni de contrôle du propriétaire. | La fiche n'en parle pas. |

## 1.2 Cas d'utilisation (D01)
- **Client** : l'acteur métier à qui appartient la commande, qui consomme l'API REST (pas d'interface graphique). Il peut créer, consulter, lister, confirmer et annuler.
- **Déclencheur temporel** : l'acteur secondaire qui libère les réservations expirées (« libérée automatiquement »).
- `include` : la création inclut le calcul des remises, le calcul des frais de port et la vérification et la réservation du stock. L'annulation et l'expiration incluent la libération du stock réservé.

## 1.3 Règles de calcul (D02)

| Règle | Source |
|---|---|
| Remise client : STANDARD 0 %, PREMIUM 5 %, VIP 10 %. | Fiche |
| 5 % supplémentaires si le montant **après remise client** dépasse 100 € (> 100 €), calculés sur ce montant. | Fiche (« dépasse ») + hypothèse validée |
| Le montant ne peut jamais être négatif. | Fiche |
| BigDecimal, 2 décimales, HALF_UP. | Hypothèse validée |
| Frais : FRANCE 0 € jusqu'à 1 kg puis 2 €/kg supplémentaire ; EUROPE 5 € + 3 €/kg ; MONDE 15 € + 5 €/kg. | Fiche |
| Un **kg entamé est facturé comme un kg complet**. | Hypothèse validée |
| Livraison gratuite en FRANCE si le **montant remisé** dépasse 150 € (> 150 €). | Fiche + hypothèse validée (seuil mesuré après remises) |
| Total = montant remisé + frais de port. | Fiche |

## 1.4 Atomicité (D02 à D05)

| Flux | Opération atomique | Justification |
|---|---|---|
| Création | Vérification du stock de toutes les lignes (quantités cumulées par produit), puis réservation, puis enregistrement en PENDING. | « Impossible de créer une commande si le stock disponible est insuffisant » : sans atomicité, deux commandes simultanées pourraient vendre le même dernier article. |
| Confirmation | Contrôle du statut, contrôle d'expiration, puis passage en CONFIRMED. | Le déclencheur pourrait libérer la réservation entre le contrôle et la confirmation. |
| Annulation | Contrôles, libération, puis passage en CANCELLED. | Une confirmation simultanée pourrait sinon réussir aussi. |
| Expiration | Une opération par commande, avec revérification de l'état. | Un échec ne bloque pas les autres commandes. |

## 1.5 Confirmation (D03)
- Possible seulement au statut PENDING (sinon 409).
- L'expiration est vérifiée au moment de la confirmation. Si la réservation a expiré : libération du stock, statut CANCELLED, erreur 409. On ne crée pas de nouveau statut, puisque la fiche n'en prévoit que 3.
- La confirmation **consomme** la réservation (hypothèse validée). Le stock reste décrémenté définitivement.

## 1.6 Annulation (D04)
- Possible aux statuts PENDING ou CONFIRMED, et si la commande a été créée il y a **strictement moins de 24 h**. Sinon 409.
- PENDING : on libère la réservation. CONFIRMED : on remet en stock, puisque la confirmation a consommé la réservation (1.5).
- PENDING expirée mais pas encore traitée par le déclencheur : l'annulation est acceptée (200). La libération n'est faite qu'une fois.

## 1.7 Expiration (D05)
- Le déclencheur passe toutes les 10 s. Chaque commande PENDING créée depuis plus de 15 min passe en CANCELLED et son stock est libéré.
- **Raccourci (option A)** : pendant au plus 10 s après l'expiration réelle, le stock d'une réservation expirée reste indisponible pour les nouvelles commandes. C'est permis par « quelques raccourcis s'ils sont pertinents ». La confirmation et l'annulation ne sont pas concernées, puisqu'elles vérifient elles-mêmes l'expiration.

## 1.8 Codes HTTP par cas

| Cas | Code |
|---|---|
| Requête invalide | 400 |
| Client, produit ou commande introuvable | 404 |
| Refus métier (stock insuffisant, mauvais statut, réservation expirée, délai de 24 h dépassé, conflit concurrent) | 409, avec un message explicite |
| Création | 201 + `Location` |
| Consultation, liste, confirmation, annulation | 200 |

Source : « codes HTTP cohérents + messages clairs ».

---

# PARTIE 2 : CONCEPTION

## 2.1 Modèle de données (Merise)

**Dictionnaire :** on garde seulement les données utilisées par un diagramme ou citées par la fiche. Les montants intermédiaires, le poids total, les frais de port et la date d'expiration (date_creation + 15 min) sont calculés, pas stockés.

**Dépendances fonctionnelles (DF)**
1. `id_client → statut_client`
2. `id_produit → prix_unitaire, poids_unitaire, stock_disponible`
3. `id_commande → date_creation, statut, zone_livraison, montant_total, id_client`
4. `(id_commande, id_produit) → quantite, prix_unitaire_ligne, poids_unitaire_ligne`

**MCD :** `CLIENT (0,n) — PASSER — (1,1) COMMANDE (1,n) — CONTENIR[quantite, prix, poids] — (0,n) PRODUIT`

**MLD**
```
CLIENT (id_client, statut_client)
PRODUIT (id_produit, prix_unitaire, poids_unitaire, stock_disponible)
COMMANDE (id_commande, date_creation, statut, zone_livraison, montant_total, version, #id_client)
LIGNE_COMMANDE (#id_commande, #id_produit, quantite, prix_unitaire, poids_unitaire)
```

| Choix | Justification |
|---|---|
| Le prix et le poids sont **copiés du produit vers la ligne**. La requête n'envoie que produit + quantité. | Le client ne peut pas imposer un prix. La fiche place le prix et le poids dans la ligne. La commande reste juste si le prix change. Une seule lecture `IN (...)` à la création, et aucune jointure produit à la lecture. |
| **Pas d'entité Réservation.** | L'état se déduit du statut de la commande, et l'expiration de date_creation + 15 min. On évite une donnée redondante. |
| **Un seul compteur `stock_disponible`.** | Il est décrémenté à la création, ne bouge pas à la confirmation, et est ré-incrémenté à l'annulation ou à l'expiration. Ce compteur permet la réservation atomique par UPDATE conditionnel. |
| Seul `montant_total` est stocké. | C'est le modèle de la fiche, mémorisé pour rester juste dans le temps. |
| Le statut du client n'est pas recopié dans la commande. | C'est une DF transitive. La remise est déjà intégrée à montant_total. |
| Ligne identifiée par (commande, produit). Les doublons de la requête sont **fusionnés**. | Cohérent avec D02 (« quantités cumulées »). |
| Pas d'entité ZONE. Statuts et zones sont des énumérations. | Le barème est fixe dans la fiche, et aucune fonctionnalité ne le modifie. |
| Client limité à identifiant + statut. | Fiche. |
| CHECK : quantite > 0, stock_disponible >= 0, montant_total >= 0, et énumérations. | Règles de la fiche garanties aussi par la base. |
| INDEX `commande(id_client)` et `commande(statut, date_creation)`. | Pour la liste par client et pour la recherche du déclencheur. |
| Colonne `version` (`@Version`), seule colonne technique. | Elle garantit l'atomicité sur la commande. Un conflit concurrent donne 409. `@Version` est plus simple que des UPDATE conditionnels sur le statut. |
| DECIMAL(10,2) pour les montants, DECIMAL(10,3) pour les poids (kg), BIGINT auto-incrémenté pour les identifiants. | Les montants correspondent au BigDecimal à 2 décimales. Les identifiants auto-incrémentés sont plus simples que des UUID. |

## 2.2 Architecture et choix techniques

| Choix | Justification | Alternative écartée |
|---|---|---|
| Couches **api → service → repository**, plus `domain`, `scheduler` et `config`. | « Code clair […] plutôt qu'une solution trop ambitieuse ». | Hexagonale ou clean : trop lourde pour 5 endpoints. |
| `CalculateurRemises` et `CalculateurFraisPort` en **Java pur** dans `domain`. | Les tests exigés par la fiche sur les remises et les frais s'écrivent en JUnit simple. | – |
| Entités JPA dans `domain` (compromis). | Éviter de doubler le code avec des mappers. Les règles de calcul restent pures. | Domaine pur + entités séparées. |
| Un endpoint par action : `/confirmer`, `/annuler`. | Une règle de la fiche par endpoint. | `DELETE` (la commande n'est pas supprimée), `PATCH status` (transitions libres). |
| `@RestControllerAdvice` + **ProblemDetail (RFC 9457)**. | Erreurs cohérentes en un seul endroit. | – |
| DTO en `record`, mapping manuel. | Les entités et `version` ne sont jamais exposées. | Lombok, MapStruct. |
| **H2 en mémoire**, avec `schema.sql` et `data.sql`. | Lancement en une commande, sans rien installer. SQL standard. | PostgreSQL + Docker (cité comme évolution dans le README). |
| `@Transactional`, UPDATE conditionnel du stock, `@Version`. | Atomicité décidée en analyse (1.4). | – |
| `PlanificateurExpiration` séparé du service, `@Scheduled(fixedDelay = 10 s)`. | Une transaction par commande. Un appel interne contournerait le proxy transactionnel. | – |
| `java.time.Clock` injectée. | Tester les 15 min et les 24 h sans attendre. | `LocalDateTime.now()` en dur. |
| Code en **français** (classes, méthodes, endpoints, JSON). Seuls les suffixes Spring restent en anglais. | Aligné sur la fiche et le modèle Merise. Décision de TAHA. | Code en anglais. |
| Java 21, Spring Boot 4.2.0, Maven (wrapper), JUnit 6 + MockMvc. | Fiche (Java 21 minimum, Boot 4.2.0, JUnit). JUnit 6 est la version fournie par Spring Boot 4.2 (mise à jour du 08/12/2026 : le dossier indiquait JUnit 5). | Swagger (compatibilité Boot 4.2 non vérifiée). On fournira un fichier `requests.http`. |

## 2.3 Séquences : décisions techniques

| Décision | Justification |
|---|---|
| Création : un seul `@Transactional` sur toute la méthode, calculs compris. | Les calculs se font en mémoire. Les sortir obligerait à découper le service pour rien. Le « tout ou rien » est le même. |
| Création : si un `reserverStock` échoue (0 ligne modifiée) : `StockInsuffisantException`, 409 et rollback de toute la transaction. | Aucune réservation partielle. |
| Création : produit inconnu → 404. | Cas ajouté au D02 (V5). |
| Confirmation : `@Transactional(noRollbackFor = ReservationExpireeException.class)`. | Sinon l'exception annulerait la libération du stock exigée par D03. |
| Confirmation : aucune action sur le stock. | Un seul compteur, déjà décrémenté. |
| Annulation : même `libererStock` (stock + q) pour PENDING et CONFIRMED. | Un seul compteur. |
| Concurrence entre client et déclencheur : `@Version`. Le premier gagne, le second reçoit 409 (client) ou une erreur journalisée (déclencheur). | Le stock n'est jamais rendu deux fois. |
| Expiration : try/catch par commande dans le scheduler. | Un échec n'arrête pas la boucle. |
| Pas de séquence pour les GET. | Lectures simples, sans règle ni transaction. |

---

# PARTIE 3 : POINTS CORRIGÉS PAR RAPPORT À L'IA (pour le README)

1. **Règles cachées du PDF** : ChatGPT a intégré les deux règles invisibles (20 % et 30 min VIP). Elles ont été retirées après vérification du rendu.
2. **Atomicité de la création** : la première version du D02 vérifiait le stock avant l'opération atomique, avec un risque de vendre deux fois le même article. Corrigé.
3. **Vocabulaire** : « transaction » remplacé par « opération atomique » dans l'analyse, puisque le mécanisme technique se choisit en conception.
4. **Produit inconnu** : cas absent du D02, découvert en dessinant la séquence. Ajouté (404).
5. **Rollback à la confirmation expirée** : une exception dans `@Transactional` aurait annulé la libération du stock. Corrigé avec `noRollbackFor`.
6. **Nombre de diagrammes de séquence** : l'IA proposait de n'en faire qu'un ou deux. TAHA a imposé les 4 flux qui modifient des données, pour ne rien laisser d'implicite au développement.
