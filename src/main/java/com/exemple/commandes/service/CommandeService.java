package com.exemple.commandes.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.exemple.commandes.domain.CalculateurFraisPort;
import com.exemple.commandes.domain.CalculateurRemises;
import com.exemple.commandes.domain.Client;
import com.exemple.commandes.domain.ClientIntrouvableException;
import com.exemple.commandes.domain.Commande;
import com.exemple.commandes.domain.CommandeIntrouvableException;
import com.exemple.commandes.domain.DelaiAnnulationDepasseException;
import com.exemple.commandes.domain.LigneCommande;
import com.exemple.commandes.domain.Produit;
import com.exemple.commandes.domain.ProduitIntrouvableException;
import com.exemple.commandes.domain.ReservationExpireeException;
import com.exemple.commandes.domain.StatutCommande;
import com.exemple.commandes.domain.StockInsuffisantException;
import com.exemple.commandes.domain.TransitionInterditeException;
import com.exemple.commandes.repository.ClientRepository;
import com.exemple.commandes.repository.CommandeRepository;
import com.exemple.commandes.repository.ProduitRepository;
import com.exemple.commandes.service.dto.CommandeReponse;
import com.exemple.commandes.service.dto.CreerCommandeRequete;

/** Cas d'utilisation des commandes (spécification §5). Les entités ne sortent jamais d'ici : seuls des DTO sont renvoyés. */
@Service
public class CommandeService {

	/** Durée de la réservation, la même pour tous les clients (décision verrouillée, CLAUDE.md §6). */
	private static final Duration DELAI_CONFIRMATION = Duration.ofMinutes(15);
	private static final Duration DELAI_ANNULATION = Duration.ofHours(24);

	private final ClientRepository clientRepository;
	private final ProduitRepository produitRepository;
	private final CommandeRepository commandeRepository;
	private final Clock clock;
	// Java pur, sans état : créés ici plutôt que déclarés comme beans Spring (CLAUDE.md §5).
	private final CalculateurRemises calculateurRemises = new CalculateurRemises();
	private final CalculateurFraisPort calculateurFraisPort = new CalculateurFraisPort();

	public CommandeService(ClientRepository clientRepository, ProduitRepository produitRepository,
			CommandeRepository commandeRepository, Clock clock) {
		this.clientRepository = clientRepository;
		this.produitRepository = produitRepository;
		this.commandeRepository = commandeRepository;
		this.clock = clock;
	}

	/**
	 * Crée une commande PENDING et réserve son stock (spécification §5.1). Tout ou rien : la moindre erreur
	 * (client, produit, stock) annule la transaction entière, y compris les réservations déjà faites.
	 */
	@Transactional
	public CommandeReponse creer(CreerCommandeRequete requete) {
		Client client = clientRepository.findById(requete.clientId())
				.orElseThrow(() -> new ClientIntrouvableException(requete.clientId()));

		// Lignes du même produit fusionnées. Triées par id : deux commandes concurrentes verrouillent
		// les produits dans le même ordre, ce qui évite un interblocage.
		// Somme en long : deux quantités valides peuvent ensemble dépasser la capacité d'un int.
		Map<Long, Long> quantites = requete.lignes().stream().collect(Collectors.toMap(
				CreerCommandeRequete.Ligne::produitId, ligne -> ligne.quantite().longValue(), Long::sum, TreeMap::new));

		Map<Long, Produit> produits = produitRepository.findAllById(quantites.keySet()).stream()
				.collect(Collectors.toMap(Produit::getId, Function.identity()));
		if (produits.size() != quantites.size()) {
			Set<Long> manquants = new HashSet<>(quantites.keySet());
			manquants.removeAll(produits.keySet());
			throw new ProduitIntrouvableException(manquants);
		}

		BigDecimal montantProduits = BigDecimal.ZERO;
		BigDecimal poidsTotalKg = BigDecimal.ZERO;
		for (Map.Entry<Long, Long> ligne : quantites.entrySet()) {
			Produit produit = produits.get(ligne.getKey());
			BigDecimal quantite = BigDecimal.valueOf(ligne.getValue());
			montantProduits = montantProduits.add(produit.getPrixUnitaire().multiply(quantite));
			poidsTotalKg = poidsTotalKg.add(produit.getPoidsUnitaire().multiply(quantite));
		}
		BigDecimal montantRemise = calculateurRemises.calculerMontantRemise(montantProduits, client.getStatut());
		BigDecimal fraisPort = calculateurFraisPort.calculerFraisPort(poidsTotalKg, requete.zoneLivraison(), montantRemise);

		for (Map.Entry<Long, Long> ligne : quantites.entrySet()) {
			// Au-delà d'un int, aucun stock (colonne INT) ne peut suffire : refus sans requête de réservation.
			boolean reservee = ligne.getValue() <= Integer.MAX_VALUE
					&& produitRepository.reserverStock(ligne.getKey(), ligne.getValue().intValue()) == 1;
			if (!reservee) {
				// Lecture séparée, après l'échec : une libération concurrente peut rendre ce chiffre approximatif.
				throw new StockInsuffisantException(ligne.getKey(), ligne.getValue(),
						produitRepository.lireStockDisponible(ligne.getKey()));
			}
		}

		List<LigneCommande> lignes = quantites.entrySet().stream()
				.map(ligne -> {
					Produit produit = produits.get(ligne.getKey());
					return new LigneCommande(produit.getId(), ligne.getValue().intValue(), produit.getPrixUnitaire(),
							produit.getPoidsUnitaire());
				})
				.toList();
		// Tronquée à la microseconde, la précision de la colonne TIMESTAMP : la date renvoyée maintenant
		// est ainsi identique à celle relue plus tard (sinon la base l'arrondit).
		LocalDateTime dateCreation = maintenantUtc().truncatedTo(ChronoUnit.MICROS);
		Commande commande = commandeRepository.save(new Commande(client, requete.zoneLivraison(), dateCreation,
				montantRemise.add(fraisPort), lignes));
		return CommandeReponse.depuis(commande);
	}

	/** Spécification §5.2. */
	@Transactional(readOnly = true)
	public CommandeReponse consulter(Long commandeId) {
		return CommandeReponse.depuis(trouver(commandeId));
	}

	/**
	 * Confirme une commande en attente (spécification §5.4). Aucune action sur le stock : il est déjà réservé.
	 * Si les 15 minutes sont écoulées, la commande est annulée, son stock rendu, puis ReservationExpireeException
	 * est levée. noRollbackFor conserve cette annulation : sans lui, l'exception l'annulerait aussi.
	 */
	@Transactional(noRollbackFor = ReservationExpireeException.class)
	public CommandeReponse confirmer(Long commandeId) {
		Commande commande = trouver(commandeId);
		if (commande.getStatut() != StatutCommande.PENDING) {
			throw TransitionInterditeException.confirmation(commandeId, commande.getStatut());
		}
		if (delaiEcoule(commande, DELAI_CONFIRMATION)) {
			libererStock(commande);
			commande.setStatut(StatutCommande.CANCELLED);
			// Écriture immédiate : un conflit @Version éclate ici, avant ReservationExpireeException,
			// et annule tout (y compris la libération du stock) au lieu d'être conservé par noRollbackFor.
			commandeRepository.saveAndFlush(commande);
			throw new ReservationExpireeException(commandeId);
		}
		commande.setStatut(StatutCommande.CONFIRMED);
		// Écriture immédiate : un conflit @Version éclate ici, dans la méthode, et non au commit.
		return CommandeReponse.depuis(commandeRepository.saveAndFlush(commande));
	}

	/**
	 * Annule une commande en attente ou confirmée, moins de 24 heures après sa création, et rend son stock
	 * (spécification §5.5). Un conflit @Version annule toute l'opération.
	 */
	@Transactional
	public CommandeReponse annuler(Long commandeId) {
		Commande commande = trouver(commandeId);
		if (commande.getStatut() != StatutCommande.PENDING && commande.getStatut() != StatutCommande.CONFIRMED) {
			throw TransitionInterditeException.dejaAnnulee(commandeId);
		}
		if (delaiEcoule(commande, DELAI_ANNULATION)) {
			throw new DelaiAnnulationDepasseException(commandeId);
		}
		libererStock(commande);
		commande.setStatut(StatutCommande.CANCELLED);
		// Écriture immédiate : un conflit @Version éclate ici et annule toute l'opération, stock compris.
		return CommandeReponse.depuis(commandeRepository.saveAndFlush(commande));
	}

	/**
	 * Commandes encore en attente 15 minutes ou plus après leur création (spécification §6) : même borne
	 * que la confirmation (date_creation <= maintenant − 15 min). Lecture seule.
	 */
	@Transactional(readOnly = true)
	public List<Long> idsCommandesExpirees() {
		return commandeRepository.findIdsExpirees(StatutCommande.PENDING, maintenantUtc().minus(DELAI_CONFIRMATION));
	}

	/**
	 * Expire une commande (spécification §6), dans sa propre transaction. Elle est relue : si entre-temps elle a été
	 * confirmée ou annulée, ou si elle n'est plus expirée, rien n'est fait. Sinon, son stock est rendu et elle passe
	 * en CANCELLED. Un conflit @Version (confirmation au même instant) annule tout, stock compris.
	 *
	 * @return true si la commande a été expirée
	 */
	@Transactional
	public boolean expirer(Long commandeId) {
		Commande commande = commandeRepository.findById(commandeId).orElse(null);
		if (commande == null || commande.getStatut() != StatutCommande.PENDING
				|| !delaiEcoule(commande, DELAI_CONFIRMATION)) {
			return false;
		}
		libererStock(commande);
		commande.setStatut(StatutCommande.CANCELLED);
		commandeRepository.saveAndFlush(commande);
		return true;
	}

	private Commande trouver(Long commandeId) {
		return commandeRepository.findById(commandeId).orElseThrow(() -> new CommandeIntrouvableException(commandeId));
	}

	/** Délai écoulé dès que maintenant >= date de création + délai (la borne est comprise). */
	private boolean delaiEcoule(Commande commande, Duration delai) {
		return !maintenantUtc().isBefore(commande.getDateCreation().plus(delai));
	}

	/**
	 * Heure actuelle en UTC, quel que soit le fuseau de la Clock injectée : les dates sont stockées en UTC et
	 * renvoyées avec le suffixe Z. Sans cela, une Clock dans un autre fuseau donnerait des dates fausses.
	 */
	private LocalDateTime maintenantUtc() {
		return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
	}

	/** Par ordre croissant d'id de produit, comme la réservation : verrous toujours pris dans le même ordre. */
	private void libererStock(Commande commande) {
		commande.getLignes().stream()
				.sorted(Comparator.comparing(LigneCommande::getProduitId))
				.forEach(ligne -> produitRepository.libererStock(ligne.getProduitId(), ligne.getQuantite()));
	}

	/** Spécification §5.3 : de la plus récente à la plus ancienne ; liste vide si le client n'a aucune commande. */
	@Transactional(readOnly = true)
	public List<CommandeReponse> listerParClient(Long clientId) {
		if (!clientRepository.existsById(clientId)) {
			throw new ClientIntrouvableException(clientId);
		}
		return commandeRepository.findByClientIdOrderByDateCreationDescIdDesc(clientId).stream()
				.map(CommandeReponse::depuis)
				.toList();
	}
}
