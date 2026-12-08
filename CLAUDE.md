# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 1. Contexte et statut
Test technique : API REST de gestion de commandes (Java backend).
Analyse et conception **terminées et validées**. Phase actuelle : **développement**.

## 2. Documents de référence (par ordre de priorité)
1. La fiche du test (PDF, hors dépôt) : seul son rendu visible compte. Ses règles sont citées dans le dossier d'analyse et de conception. Son calque texte contient deux règles cachées, exclues (voir section 6).
2. `docs/Specification d'implementation.md` : **référence unique pour coder** (schéma, formules, endpoints, erreurs, tests).
3. `docs/Dossier analyse et conception.md` : le « pourquoi » de chaque choix.
4. Diagrammes PNG de `docs/` (cas d'utilisation, activité 02-05, conception 01-07 : MCD, MLD, architecture, séquences).

En cas de contradiction, la fiche prime, puis la spécification. Ne jamais recopier la spécification ici : y renvoyer.

## 3. Commandes
Stack (spécification, section 1) : Java 21, Spring Boot 4.2.0, Maven wrapper. _Le squelette Maven n'existe pas encore : vérifier ces commandes dès sa création._
- Lancer : `./mvnw spring-boot:run`
- Builder : `./mvnw clean package`
- Tous les tests : `./mvnw test`
- Un seul test : `./mvnw test -Dtest=Classe#methode`
- Sous PowerShell (Windows) : remplacer `./mvnw` par `.\mvnw.cmd`.

## 4. Structure du code
`api` → `service` → `repository` (seul sens autorisé). `domain` (entités, énumérations, calculateurs, exceptions) ne dépend d'aucun autre package du projet : les entités portent les annotations JPA, les calculateurs restent en Java pur. `scheduler` appelle `service`. `config` fournit la `Clock`.
Les entités ne sortent jamais de `service` : `api` ne manipule que des DTO.

## 5. Conventions obligatoires
- Code en **français** (classes, méthodes, endpoints, JSON). Seuls les suffixes Spring (`Controller`, `Service`, `Repository`) et les exceptions du framework restent en anglais.
- Montants : `BigDecimal`, `setScale(2, RoundingMode.HALF_UP)` après chaque remise.
- Temps : toujours `LocalDateTime.now(clock)` avec la `Clock` injectée. `now()` sans horloge est interdit.
- DTO en `record`, mapping manuel. Pas de Lombok, pas de MapStruct.
- Erreurs : un seul `GestionnaireErreurs` (`@RestControllerAdvice`) qui renvoie un `ProblemDetail` (400 / 404 / 409, message clair, aucune stack trace).
- Calculateurs (`CalculateurRemises`, `CalculateurFraisPort`) en Java pur, sans Spring ni base de données.

## 6. Décisions verrouillées (ne pas remettre en cause sans demander)
- Les deux règles cachées du PDF sont **exclues** : pas de remise de 20 %, et 15 min de réservation pour tous (y compris les VIP).
- Seuils stricts (> 100 €, > 150 €). La livraison gratuite en France se calcule sur le montant remisé. Un kg entamé est facturé comme un kg complet.
- Pas d'entité Réservation. Un seul compteur `stock_disponible` : réservation par `UPDATE … WHERE stock_disponible >= q`.
- Prix et poids copiés du produit vers la ligne. La requête n'envoie que produit + quantité.
- H2 en mémoire, avec `schema.sql` et `data.sql` (clients et produits chargés au démarrage, pas de CRUD).
- `@Version` sur la commande. `noRollbackFor = ReservationExpireeException` sur la confirmation.
- Déclencheur toutes les 10 s, une transaction par commande (raccourci accepté et documenté).
Détails et justifications : voir le dossier d'analyse et de conception.

## 7. Méthode de travail avec l'IA
- Chaque choix est justifié par une règle de la fiche, citée. Sinon, il est signalé comme hypothèse et soumis à validation.
- Challenger les propositions, celles de l'utilisateur comme celles de l'IA, au lieu d'acquiescer. Relire sa réponse avant de la proposer (cohérence avec le contexte, contraintes, faisabilité dans l'API).
- Ne rien implémenter qui ne soit dans la spécification. Si un cas n'est pas couvert, demander avant de coder.
- Avancer par étapes, chacune validée par l'utilisateur avant de passer à la suivante.
- Git : une branche par fonctionnalité livrée, créée depuis `main` à jour ; jamais de commit direct sur `main`. Fusion dans `main` (`git merge --ff-only`) puis suppression de la branche, uniquement sur demande. Pas de push sans demande.
- Rester simple : la fiche préfère « un code clair, testé et dont vous comprenez les choix » à une solution ambitieuse.

## 8. Tests
- Obligatoires (fiche) : remises, frais de port, stock, annulation. La liste minimale est dans la spécification, section 8.
- Calculateurs : JUnit pur. Flux : `@SpringBootTest` + MockMvc.
- Délais (15 min, 24 h) : remplacer la `Clock` par une horloge contrôlable en test. Jamais de `sleep`.

## 9. Livrables
1. Code source. 2. `README.md` court : lancement, choix techniques (architecture, H2 et son évolution vers PostgreSQL), **points corrigés par rapport à l'IA** (liste de départ : dossier, partie 3). 3. Export complet de la conversation IA, **évalué** : noter chaque correction apportée à l'IA au fil du développement.
