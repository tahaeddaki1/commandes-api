package com.exemple.commandes.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Montant des produits après remises (spécification §4). Java pur : ni Spring ni base de données.
 * <ol>
 * <li>Remise client : STANDARD 0 %, PREMIUM 5 %, VIP 10 %.</li>
 * <li>Si le résultat dépasse strictement 100 €, 5 % de remise supplémentaire.</li>
 * <li>Le montant ne descend jamais sous 0.</li>
 * </ol>
 * Chaque remise est arrondie à 2 décimales (HALF_UP).
 */
public class CalculateurRemises {

	private static final BigDecimal SEUIL_REMISE_SUPPLEMENTAIRE = new BigDecimal("100");
	private static final BigDecimal TAUX_REMISE_SUPPLEMENTAIRE = new BigDecimal("0.05");
	private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

	public BigDecimal calculerMontantRemise(BigDecimal montantProduits, StatutClient statutClient) {
		BigDecimal apresRemiseClient = appliquerRemise(montantProduits, tauxRemiseClient(statutClient));
		BigDecimal resultat = apresRemiseClient.compareTo(SEUIL_REMISE_SUPPLEMENTAIRE) > 0
				? appliquerRemise(apresRemiseClient, TAUX_REMISE_SUPPLEMENTAIRE)
				: apresRemiseClient;
		return resultat.compareTo(ZERO) < 0 ? ZERO : resultat;
	}

	private static BigDecimal tauxRemiseClient(StatutClient statutClient) {
		return switch (statutClient) {
			case STANDARD -> BigDecimal.ZERO;
			case PREMIUM -> new BigDecimal("0.05");
			case VIP -> new BigDecimal("0.10");
		};
	}

	private static BigDecimal appliquerRemise(BigDecimal montant, BigDecimal taux) {
		return montant.multiply(BigDecimal.ONE.subtract(taux)).setScale(2, RoundingMode.HALF_UP);
	}
}
