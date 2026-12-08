package com.exemple.commandes.domain;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/**
 * Produit chargé par data.sql. Le stock ne se modifie jamais par cette entité :
 * uniquement par ProduitRepository.reserverStock / libererStock (UPDATE atomique, spécification §5).
 */
@Entity
public class Produit {

	@Id
	@Column(name = "id_produit")
	private Long id;

	@Column(nullable = false, precision = 10, scale = 2)
	private BigDecimal prixUnitaire;

	@Column(nullable = false, precision = 10, scale = 3)
	private BigDecimal poidsUnitaire;

	@Column(nullable = false)
	private int stockDisponible;

	protected Produit() {
		// Pour JPA.
	}

	public Long getId() {
		return id;
	}

	public BigDecimal getPrixUnitaire() {
		return prixUnitaire;
	}

	public BigDecimal getPoidsUnitaire() {
		return poidsUnitaire;
	}

	public int getStockDisponible() {
		return stockDisponible;
	}
}
