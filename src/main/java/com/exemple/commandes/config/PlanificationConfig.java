package com.exemple.commandes.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Active la planification (@Scheduled, spécification §1 et §6). Active par défaut ; les tests la coupent
 * (src/test/resources/config/application.properties) pour qu'aucun passage automatique ne les perturbe.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "commandes.planificateur.actif", havingValue = "true", matchIfMissing = true)
public class PlanificationConfig {
}
