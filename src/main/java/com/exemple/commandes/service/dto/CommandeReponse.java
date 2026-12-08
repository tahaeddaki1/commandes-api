package com.exemple.commandes.service.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import com.exemple.commandes.domain.Commande;
import com.exemple.commandes.domain.LigneCommande;
import com.exemple.commandes.domain.StatutCommande;
import com.exemple.commandes.domain.ZoneLivraison;

/**
 * Commande renvoyée par l'API (spécification §5, CommandeReponse). La version JPA n'est jamais exposée.
 * dateCreation porte son fuseau (UTC, suffixe « Z » en JSON) : un client ne peut pas la prendre pour une heure locale.
 */
public record CommandeReponse(
		Long id,
		Long clientId,
		StatutCommande statut,
		ZoneLivraison zoneLivraison,
		OffsetDateTime dateCreation,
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
				// Stockée en LocalDateTime UTC (horloge UTC, ClockConfig) : on lui rattache simplement son fuseau.
				commande.getDateCreation().atOffset(ZoneOffset.UTC),
				commande.getMontantTotal(),
				commande.getLignes().stream().map(Ligne::depuis).toList());
	}
}
