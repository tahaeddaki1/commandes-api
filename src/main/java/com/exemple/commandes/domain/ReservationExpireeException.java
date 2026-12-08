package com.exemple.commandes.domain;

/**
 * Confirmation trop tardive (409, spécification §5.4) : la commande vient d'être annulée et son stock rendu.
 * Cette annulation est conservée malgré l'exception (noRollbackFor sur CommandeService.confirmer).
 */
public class ReservationExpireeException extends RuntimeException {

	public ReservationExpireeException(Long commandeId) {
		super("Réservation expirée : la commande " + commandeId + " n'a pas été confirmée dans les 15 minutes ; "
				+ "elle est annulée et son stock rendu");
	}
}
