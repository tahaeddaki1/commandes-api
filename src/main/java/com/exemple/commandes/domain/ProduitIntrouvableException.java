package com.exemple.commandes.domain;

import java.util.Collection;
import java.util.stream.Collectors;

/** Un ou plusieurs produits absents de la base (404, spécification §5.1) : tous les ids manquants sont listés. */
public class ProduitIntrouvableException extends RuntimeException {

	public ProduitIntrouvableException(Collection<Long> produitIds) {
		super((produitIds.size() > 1 ? "Produits introuvables : " : "Produit introuvable : ")
				+ produitIds.stream().sorted().map(String::valueOf).collect(Collectors.joining(", ")));
	}
}
