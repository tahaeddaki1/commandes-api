package com.exemple.commandes.service.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import com.exemple.commandes.domain.Commande;
import com.exemple.commandes.domain.LigneCommande;
import com.exemple.commandes.domain.StatutCommande;
import com.exemple.commandes.domain.ZoneLivraison;

/** Commande renvoyée par l'API (spécification §5, CommandeReponse). La version JPA n'est jamais exposée. */
public record CommandeReponse(
		Long id,
		Long clientId,
		StatutCommande statut,
		ZoneLivraison zoneLivraison,
		LocalDateTime dateCreation,
		BigDecimal montantTotal,
		List<Ligne> lignes) {

	public record Ligne(Long produitId, int quantite, BigDecimal prixUnitaire, BigDecimal poidsUnitaire) {

		static Ligne depuis(LigneCommande ligne) {
			return new Ligne(ligne.getProduitId(), ligne.getQuantite(), ligne.getPrixUnitaire(), ligne.getPoidsUnitaire());
		}
	}

	/** Mapping manuel, appelé dans la transaction du service (les lignes sont chargées à la demande). */
	public static CommandeReponse depuis(Commande commande) {
		return new CommandeReponse(
				commande.getId(),
				commande.getClient().getId(),
				commande.getStatut(),
				commande.getZoneLivraison(),
				commande.getDateCreation(),
				commande.getMontantTotal(),
				commande.getLignes().stream().map(Ligne::depuis).toList());
	}
}
