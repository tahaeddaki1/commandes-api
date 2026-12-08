package com.exemple.commandes.service.dto;

import java.util.List;

import com.exemple.commandes.domain.ZoneLivraison;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

/**
 * Corps de POST /api/commandes (spécification §5.1). Seuls le produit et la quantité sont envoyés :
 * le prix et le poids viennent de la base.
 * DTO rangés dans service (et non api) pour que service ne dépende jamais de api (décision du 2026-12-08).
 */
public record CreerCommandeRequete(
		@NotNull(message = "est obligatoire") Long clientId,
		@NotNull(message = "est obligatoire") ZoneLivraison zoneLivraison,
		@NotEmpty(message = "doit contenir au moins une ligne") List<@Valid @NotNull(message = "est obligatoire") Ligne> lignes) {

	public record Ligne(
			@NotNull(message = "est obligatoire") Long produitId,
			@NotNull(message = "est obligatoire") @Min(value = 1, message = "doit être au moins 1") Integer quantite) {
	}
}
