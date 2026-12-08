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
Stack (spécification, section 1) : Java 21, Spring Boot 4.2.0, Maven wrapper (Maven 3.10.2). Package racine : `com.exemple.commandes`. Spring Boot 4 : starter `spring-boot-starter-webmvc` (et non `-web`), starters de test séparés par module (`*-test`).
- Lancer : `./mvnw spring-boot:run`
- Builder : `./mvnw clean package`
- Tous les tests : `./mvnw test`
- Un seul test : `./mvnw test -Dtest=Classe#methode`
- Sous PowerShell (Windows) : remplacer `./mvnw` par `.\mvnw.cmd`.

## 4. Structure du code
`api` → `service` → `repository` (seul sens autorisé). `domain` (entités, énumérations, calculateurs, exceptions) ne dépend d'aucun autre package du projet : les entités portent les annotations JPA, les calculateurs restent en Java pur. `scheduler` appelle `service`. `config` fournit la `Clock`.
Les entités ne sortent jamais de `service` : `api` ne manipule que des DTO, rangés dans `service/dto` pour que `service` ne dépende jamais de `api`.

## 5. Conventions obligatoires
- Code en **français** (classes, méthodes, endpoints, JSON). Seuls les suffixes Spring (`Controller`, `Service`, `Repository`) et les exceptions du framework restent en anglais.
- Montants : `BigDecimal`, `setScale(2, RoundingMode.HALF_UP)` après chaque remise.
- Temps : toujours à partir de la `Clock` injectée, en UTC (`LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)`, voir `CommandeService.maintenantUtc`). `now()` sans horloge est interdit. En JSON, les dates portent le suffixe `Z`.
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

### Définition de « terminé » : aucun livrable sans test, vérification et revue
Une fonctionnalité n'est rendue à l'utilisateur qu'après ces 5 étapes, dans l'ordre :
1. **Tests** : les tests de la spécification (§4, §8) concernés sont écrits d'abord ; `./mvnw test` passe en entier.
2. **Vérification réelle** : pour un endpoint, lancer l'application et l'appeler (`curl`) sur le cas nominal et au moins un cas d'erreur ; comparer au contrat (spécification §5 et §7). Pour un calculateur, les tests JUnit suffisent.
3. **Revue de code** : `/code-review medium` sur le diff de la branche ; chaque constat est corrigé ou justifié.
4. **Réflexion** : relire le diff contre la spécification et ce fichier ; lister ce qui n'est pas couvert, les hypothèses, ce qui n'a pas pu être vérifié.
5. **Compte rendu avec preuves** : résultat des tests, appels `curl`, constats de revue et leur traitement. Une étape manquante est signalée ; le travail n'est alors pas présenté comme terminé.

Pendant le travail : pas de commentaire à chaque étape, un seul compte rendu à la fin (étape 5). N'interrompre l'utilisateur que si une décision lui revient (cas absent de la spécification, remise en cause d'une décision verrouillée) ou en cas de blocage (outil en panne, erreur non résolue). Les messages d'étape éventuels tiennent en une ligne.

La revue par l'IA ne remplace pas celle de l'utilisateur : chacune de ses corrections est notée pour le livrable 3.

### Outillage
- Skills : `source-driven-development` (vérifier dans la doc officielle Spring Boot 4.2 avant d'écrire config, tests d'intégration, `ProblemDetail`, `@Version`, `@Scheduled`) ; `tdd-skill` (chaque fonctionnalité) ; `/code-review medium` (avant chaque fusion) ; `debugging-and-error-recovery` (test en échec sans cause évidente). Ne pas utiliser `git-sync` : il contredit la règle git ci-dessus.
- Les fichiers `.java` s'écrivent uniquement avec Write/Edit (jamais par redirection shell, `sed -i` ou `Set-Content`), pour passer par le contrôle ci-dessous.
- Hooks (`.claude/settings.json`, scripts Node dans `.claude/hooks/`). Ce sont des **garde-fous au mieux**, pas une preuve : ils ne dispensent ni des tests ni de la revue.
  - `garde-regles-java` : refuse un contenu Java avec `now()` sans `Clock`, `new BigDecimal(<littéral flottant>)`, Lombok/MapStruct, un import d'un autre package du projet dans `domain`, Spring/JPA dans un calculateur ; refuse les commandes shell qui écrivent un `.java`. Non détecté : `new BigDecimal(variableDouble)`, noms entièrement qualifiés sans `import`.
  - `garde-commit-main` : refuse `git commit` sur `main`, et toute commande qui change de branche (ou utilise `git -C`) et commite en même temps.
  - `tests-avant-livraison` (Stop) : si des `.java`, `.sql`, `.properties`, `.yml` ou le `pom.xml` diffèrent du dernier commit et n'ont pas déjà passé les tests, lance `./mvnw -q test` ; un échec empêche de rendre la main (une fois, puis avertissement pour éviter une boucle).
  - Faux positif : corriger le script. Faux négatif découvert : l'ajouter au script et le noter comme correction.

## 8. Tests
- Obligatoires (fiche) : remises, frais de port, stock, annulation. La liste minimale est dans la spécification, section 8.
- Calculateurs : JUnit pur. Flux : `@SpringBootTest` + MockMvc.
- Délais (15 min, 24 h) : remplacer la `Clock` par une horloge contrôlable en test. Jamais de `sleep`.

## 9. Livrables
1. Code source. 2. `README.md` court : lancement, choix techniques (architecture, H2 et son évolution vers PostgreSQL), **points corrigés par rapport à l'IA** (liste de départ : dossier, partie 3). 3. Export complet de la conversation IA, **évalué** : noter chaque correction apportée à l'IA au fil du développement.
