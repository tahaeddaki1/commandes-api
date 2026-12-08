package com.exemple.commandes.api;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.exemple.commandes.service.CommandeService;

/**
 * Un conflit @Version donne 409 (spécification §5.4 point 5, §5.5 point 5 et §7).
 * Le conflit lui-même est prouvé avec la vraie base dans ConfirmationAnnulationCommandeTest ;
 * ici, seule la traduction HTTP est vérifiée, avec un service simulé.
 */
@WebMvcTest(CommandeController.class)
class ConflitDeVersionHttpTest {

	private static final String MESSAGE =
			"La commande a été modifiée en même temps par une autre opération : relire la commande puis réessayer";

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private CommandeService commandeService;

	@Test
	void renvoie409SurUnConflitDeVersionHibernate() throws Exception {
		when(commandeService.confirmer(1L)).thenThrow(new ObjectOptimisticLockingFailureException("Commande", 1L));

		mvc.perform(post("/api/commandes/{id}/confirmer", 1))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.title").value("Conflit"))
				.andExpect(jsonPath("$.detail").value(MESSAGE));
	}

	/** La classe parente, indépendante de Hibernate : un conflit traduit autrement donne aussi 409. */
	@Test
	void renvoie409SurUnConflitDeVersionGenerique() throws Exception {
		when(commandeService.annuler(1L)).thenThrow(new OptimisticLockingFailureException("conflit"));

		mvc.perform(post("/api/commandes/{id}/annuler", 1))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.detail").value(MESSAGE));
	}
}
