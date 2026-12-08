package com.exemple.commandes.domain;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * Ligne d'une commande. Le prix et le poids sont copiés du produit à la création (spécification §5.1) :
 * un changement de prix ultérieur ne modifie pas une commande passée.
 * Valeur sans identité propre (clé en base : id_commande + id_produit), jamais modifiée après création.
 */
@Embeddable
public class LigneCommande {

	@Column(name = "id_produit", nullable = false)
	private Long produitId;

	@Column(nullable = false)
	private int quantite;

	@Column(nullable = false, precision = 10, scale = 2)
	private BigDecimal prixUnitaire;

	@Column(nullable = false, precision = 10, scale = 3)
	private BigDecimal poidsUnitaire;

	protected LigneCommande() {
		// Pour JPA.
	}

	public LigneCommande(Long produitId, int quantite, BigDecimal prixUnitaire, BigDecimal poidsUnitaire) {
		this.produitId = produitId;
		this.quantite = quantite;
		this.prixUnitaire = prixUnitaire;
		this.poidsUnitaire = poidsUnitaire;
	}

	public Long getProduitId() {
		return produitId;
	}

	public int getQuantite() {
		return quantite;
	}

	public BigDecimal getPrixUnitaire() {
		return prixUnitaire;
	}

	public BigDecimal getPoidsUnitaire() {
		return poidsUnitaire;
	}
}
