package com.exemple.commandes.domain;

/** Changement de statut interdit (409, spécification §5.4 et §5.5). */
public class TransitionInterditeException extends RuntimeException {

	private TransitionInterditeException(String message) {
		super(message);
	}

	/** Confirmation d'une commande qui n'est plus en attente. */
	public static TransitionInterditeException confirmation(Long commandeId, StatutCommande statut) {
		String etat = statut == StatutCommande.CONFIRMED ? "elle est déjà confirmée" : "elle est annulée";
		return new TransitionInterditeException("La commande " + commandeId + " ne peut pas être confirmée : " + etat);
	}

	/** Annulation d'une commande déjà annulée. */
	public static TransitionInterditeException dejaAnnulee(Long commandeId) {
		return new TransitionInterditeException("La commande " + commandeId + " est déjà annulée");
	}
}
