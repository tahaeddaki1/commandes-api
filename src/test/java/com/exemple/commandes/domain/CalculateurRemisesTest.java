package com.exemple.commandes.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Règles de remise (spécification §4) : remise client, puis 5 % si le montant dépasse strictement 100 €. */
class CalculateurRemisesTest {

	private final CalculateurRemises calculateur = new CalculateurRemises();

	@ParameterizedTest(name = "{0}, {1} € → {2} €")
	@CsvSource({
			// Cas obligatoires du tableau de la spécification §4
			"STANDARD, 80,     80.00",  // aucune remise
			"PREMIUM,  100,    95.00",  // 95 ≤ 100 : pas de 5 % supplémentaire
			"VIP,      200,    171.00", // 200 × 0,9 = 180 > 100, donc 180 × 0,95
			"STANDARD, 100,    100.00", // seuil strict : 100 n'est pas > 100
			// Compléments
			"STANDARD, 100.01, 95.01",  // juste au-dessus du seuil : 100,01 × 0,95 = 95,0095 → 95,01
			"PREMIUM,  105.27, 95.01",  // 105,27 × 0,95 = 100,0065 → 100,01 > 100, puis × 0,95 = 95,0095 → 95,01
			"PREMIUM,  33.33,  31.66",  // arrondi à 2 décimales : 31,6635 → 31,66
			"PREMIUM,  0.30,   0.29",   // égalité : 0,285 → 0,29 en HALF_UP (0,28 en HALF_EVEN)
			"VIP,      110,    99.00",  // 110 × 0,9 = 99 ≤ 100 : la remise client seule compte
			"STANDARD, 0,      0.00",
	})
	void calculeLeMontantRemise(StatutClient statut, BigDecimal montantProduits, BigDecimal attendu) {
		assertThat(calculateur.calculerMontantRemise(montantProduits, statut)).isEqualTo(attendu);
	}
}
