package com.exemple.commandes.domain;

/** Commande absente de la base (404, spécification §7). */
public class CommandeIntrouvableException extends RuntimeException {

	public CommandeIntrouvableException(Long commandeId) {
		super("Commande " + commandeId + " introuvable");
	}
}
