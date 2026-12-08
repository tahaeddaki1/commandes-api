package com.exemple.commandes.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;

/** Client chargé par data.sql, en lecture seule (pas de CRUD). */
@Entity
public class Client {

	@Id
	@Column(name = "id_client")
	private Long id;

	@Enumerated(EnumType.STRING)
	@Column(name = "statut_client", nullable = false)
	private StatutClient statut;

	protected Client() {
		// Pour JPA.
	}

	public Long getId() {
		return id;
	}

	public StatutClient getStatut() {
		return statut;
	}
}
