package com.exemple.commandes.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Version;

/**
 * Commande et ses lignes. @Version protège contre deux modifications concurrentes
 * (ex. confirmation et expiration en même temps) : la seconde échoue au lieu d'écraser la première.
 */
@Entity
public class Commande {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "id_commande")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "id_client")
	private Client client;

	@Column(nullable = false)
	private LocalDateTime dateCreation;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private StatutCommande statut;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private ZoneLivraison zoneLivraison;

	@Column(nullable = false, precision = 10, scale = 2)
	private BigDecimal montantTotal;

	@Version
	private Integer version;

	@ElementCollection
	@CollectionTable(name = "ligne_commande", joinColumns = @JoinColumn(name = "id_commande"))
	private List<LigneCommande> lignes = new ArrayList<>();

	protected Commande() {
		// Pour JPA.
	}

	/** Nouvelle commande, en attente de confirmation (PENDING). */
	public Commande(Client client, ZoneLivraison zoneLivraison, LocalDateTime dateCreation, BigDecimal montantTotal,
			List<LigneCommande> lignes) {
		this.client = client;
		this.zoneLivraison = zoneLivraison;
		this.dateCreation = dateCreation;
		this.montantTotal = montantTotal;
		this.lignes.addAll(lignes);
		this.statut = StatutCommande.PENDING;
	}

	public Long getId() {
		return id;
	}

	public Client getClient() {
		return client;
	}

	public LocalDateTime getDateCreation() {
		return dateCreation;
	}

	public StatutCommande getStatut() {
		return statut;
	}

	/** Les règles de transition (qui peut passer à quel statut) sont vérifiées par CommandeService. */
	public void setStatut(StatutCommande statut) {
		this.statut = statut;
	}

	public ZoneLivraison getZoneLivraison() {
		return zoneLivraison;
	}

	public BigDecimal getMontantTotal() {
		return montantTotal;
	}

	public Integer getVersion() {
		return version;
	}

	public List<LigneCommande> getLignes() {
		return Collections.unmodifiableList(lignes);
	}
}
