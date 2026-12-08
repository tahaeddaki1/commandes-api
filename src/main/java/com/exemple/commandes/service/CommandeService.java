package com.exemple.commandes.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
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
import com.exemple.commandes.domain.LigneCommande;
import com.exemple.commandes.domain.Produit;
import com.exemple.commandes.domain.ProduitIntrouvableException;
import com.exemple.commandes.domain.StockInsuffisantException;
import com.exemple.commandes.repository.ClientRepository;
import com.exemple.commandes.repository.CommandeRepository;
import com.exemple.commandes.repository.ProduitRepository;
import com.exemple.commandes.service.dto.CommandeReponse;
import com.exemple.commandes.service.dto.CreerCommandeRequete;

/** Cas d'utilisation des commandes (spécification §5). Les entités ne sortent jamais d'ici : seuls des DTO sont renvoyés. */
@Service
public class CommandeService {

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
		LocalDateTime dateCreation = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
		Commande commande = commandeRepository.save(new Commande(client, requete.zoneLivraison(), dateCreation,
				montantRemise.add(fraisPort), lignes));
		return CommandeReponse.depuis(commande);
	}

	/** Spécification §5.2. */
	@Transactional(readOnly = true)
	public CommandeReponse consulter(Long commandeId) {
		return commandeRepository.findById(commandeId)
				.map(CommandeReponse::depuis)
				.orElseThrow(() -> new CommandeIntrouvableException(commandeId));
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
