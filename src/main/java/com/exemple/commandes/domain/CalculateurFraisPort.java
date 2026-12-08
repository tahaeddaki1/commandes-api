package com.exemple.commandes.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Frais de port (spécification §4). Java pur : ni Spring ni base de données.
 * Le poids est arrondi au kg supérieur (un kg entamé est facturé comme un kg complet).
 * <ul>
 * <li>FRANCE : gratuit si le montant remisé dépasse strictement 150 €, sinon 2 € par kg au-delà du premier.</li>
 * <li>EUROPE : 5 € + 3 € par kg.</li>
 * <li>MONDE : 15 € + 5 € par kg.</li>
 * </ul>
 */
public class CalculateurFraisPort {

	private static final BigDecimal SEUIL_LIVRAISON_GRATUITE_FRANCE = new BigDecimal("150");

	public BigDecimal calculerFraisPort(BigDecimal poidsTotalKg, ZoneLivraison zone, BigDecimal montantRemise) {
		BigDecimal kg = poidsTotalKg.setScale(0, RoundingMode.CEILING);
		BigDecimal frais = switch (zone) {
			case FRANCE -> montantRemise.compareTo(SEUIL_LIVRAISON_GRATUITE_FRANCE) > 0
					? BigDecimal.ZERO
					: kg.subtract(BigDecimal.ONE).max(BigDecimal.ZERO).multiply(BigDecimal.valueOf(2));
			case EUROPE -> BigDecimal.valueOf(5).add(kg.multiply(BigDecimal.valueOf(3)));
			case MONDE -> BigDecimal.valueOf(15).add(kg.multiply(BigDecimal.valueOf(5)));
		};
		return frais.setScale(2, RoundingMode.HALF_UP);
	}
}
