package com.exemple.commandes.domain;

/** Stock insuffisant pour une ligne (409, spécification §5.1) : toute la création est annulée. */
public class StockInsuffisantException extends RuntimeException {

	/** La quantité demandée est un long : des lignes fusionnées peuvent dépasser la capacité d'un int. */
	public StockInsuffisantException(Long produitId, long quantiteDemandee, int stockDisponible) {
		super("Stock insuffisant pour le produit " + produitId + " : "
				+ quantiteDemandee + " demandé" + pluriel(quantiteDemandee) + ", "
				+ stockDisponible + " disponible" + pluriel(stockDisponible));
	}

	private static String pluriel(long nombre) {
		return nombre > 1 ? "s" : "";
	}
}
