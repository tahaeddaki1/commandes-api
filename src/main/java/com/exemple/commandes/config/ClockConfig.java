package com.exemple.commandes.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Horloge unique de l'application (spécification §1) : tout calcul de date passe par elle,
 * pour qu'un test puisse la remplacer par une horloge fixe ou mutable.
 * <p>
 * En UTC (décision du 2026-12-08) : les dates sont des LocalDateTime sans fuseau. En heure de Paris, le changement
 * d'heure fausserait les délais de 15 min et de 24 h d'une heure deux nuits par an. Les dates renvoyées par l'API
 * sont donc en UTC.
 */
@Configuration
public class ClockConfig {

	@Bean
	public Clock clock() {
		return Clock.systemUTC();
	}
}
