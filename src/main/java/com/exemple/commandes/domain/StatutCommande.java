package com.exemple.commandes.domain;

/** Cycle de vie d'une commande (spécification §3) : PENDING → CONFIRMED ou CANCELLED. */
public enum StatutCommande {
	PENDING,
	CONFIRMED,
	CANCELLED
}
