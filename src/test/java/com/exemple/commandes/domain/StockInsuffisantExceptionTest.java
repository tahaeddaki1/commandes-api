package com.exemple.commandes.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Message du 409 (spécification §7, exemple « 2 demandés, 1 disponible ») : accord au pluriel au-delà de 1. */
class StockInsuffisantExceptionTest {

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"2 | 1 | Stock insuffisant pour le produit 7 : 2 demandés, 1 disponible",
			"1 | 0 | Stock insuffisant pour le produit 7 : 1 demandé, 0 disponible",
			"5 | 3 | Stock insuffisant pour le produit 7 : 5 demandés, 3 disponibles",
	})
	void accordeLeMessage(long demande, int disponible, String attendu) {
		assertThat(new StockInsuffisantException(7L, demande, disponible)).hasMessage(attendu);
	}
}
