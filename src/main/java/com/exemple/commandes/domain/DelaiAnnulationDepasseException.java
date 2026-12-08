package com.exemple.commandes.domain;

/** Annulation demandée 24 heures ou plus après la création (409, spécification §5.5). */
public class DelaiAnnulationDepasseException extends RuntimeException {

	public DelaiAnnulationDepasseException(Long commandeId) {
		super("La commande " + commandeId + " ne peut plus être annulée : délai de 24 heures dépassé");
	}
}
