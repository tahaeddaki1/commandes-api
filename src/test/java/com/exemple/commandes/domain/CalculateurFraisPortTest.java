package com.exemple.commandes.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Frais de port (spécification §4) : un kg entamé est facturé comme un kg complet. */
class CalculateurFraisPortTest {

	private final CalculateurFraisPort calculateur = new CalculateurFraisPort();

	@ParameterizedTest(name = "{1}, {0} kg, montant remisé {2} € → {3} €")
	@CsvSource({
			// Cas obligatoires du tableau de la spécification §4
			"1.0,   FRANCE, 50.00,  0.00",  // 1 kg : max(0, 1 − 1) × 2
			"1.2,   FRANCE, 50.00,  2.00",  // ceil → 2 kg, (2 − 1) × 2
			"3,     FRANCE, 150.00, 4.00",  // 150 n'est pas > 150 : (3 − 1) × 2
			"3,     FRANCE, 150.01, 0.00",  // livraison gratuite au-dessus de 150 €
			"2.3,   EUROPE, 50.00,  14.00", // 5 + 3 × 3
			"0.5,   MONDE,  50.00,  20.00", // 15 + 1 × 5
			// Compléments
			"2.001, FRANCE, 50.00,  4.00",  // 1 g de plus que 2 kg : 3 kg facturés
			"0,     FRANCE, 50.00,  0.00",  // poids nul : jamais de frais négatifs
			"3,     EUROPE, 200.00, 14.00", // la gratuité ne concerne que la France
			"3,     MONDE,  200.00, 30.00", // 15 + 3 × 5
	})
	void calculeLesFraisDePort(BigDecimal poidsTotalKg, ZoneLivraison zone, BigDecimal montantRemise, BigDecimal attendu) {
		assertThat(calculateur.calculerFraisPort(poidsTotalKg, zone, montantRemise)).isEqualTo(attendu);
	}
}
