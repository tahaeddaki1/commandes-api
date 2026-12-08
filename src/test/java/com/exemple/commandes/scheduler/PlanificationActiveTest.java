package com.exemple.commandes.scheduler;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.scheduling.config.ScheduledTaskHolder;

/**
 * Planification active (réglage de production) : le déclencheur est enregistré toutes les 10 s
 * (spécification §6). Vérifié sur la liste des tâches de Spring, sans attendre les 10 s.
 */
@SpringBootTest(properties = "commandes.planificateur.actif=true")
@DirtiesContext // ferme ce contexte après le test : aucun déclencheur ne reste actif pendant les autres classes de test
class PlanificationActiveTest {

	@Autowired
	private ScheduledTaskHolder taches;

	@Test
	void enregistreLeDeclencheurToutesLes10Secondes() {
		assertThat(taches.getScheduledTasks())
				.extracting(tache -> tache.getTask())
				.filteredOn(tache -> tache.toString().contains("PlanificateurExpiration.executer"))
				.singleElement()
				.isInstanceOfSatisfying(FixedDelayTask.class,
						tache -> assertThat(tache.getIntervalDuration()).isEqualTo(Duration.ofSeconds(10)));
	}
}
