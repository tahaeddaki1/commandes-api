package com.exemple.commandes.domain;

/** Client absent de la base (404, spécification §7). */
public class ClientIntrouvableException extends RuntimeException {

	public ClientIntrouvableException(Long clientId) {
		super("Client " + clientId + " introuvable");
	}
}
