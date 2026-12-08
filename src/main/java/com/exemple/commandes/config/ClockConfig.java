package com.exemple.commandes.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Horloge unique de l'application (spécification §1) : tout calcul de date passe par elle,
 * pour qu'un test puisse la remplacer par une horloge fixe ou mutable.
 */
@Configuration
public class ClockConfig {

	@Bean
	public Clock clock() {
		return Clock.systemDefaultZone();
	}
}
