package com.exemple.commandes.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.exemple.commandes.service.CommandeService;

/**
 * Déclencheur temporel (spécification §6) : toutes les 10 s, expire les commandes restées en attente 15 minutes.
 * Ne connaît que le service (décision du 2026-12-08) : la définition de « expirée » et l'heure UTC sont au même
 * endroit que pour la confirmation. Une transaction par commande : une erreur n'empêche pas de traiter les suivantes.
 */
@Component
public class PlanificateurExpiration {

	private static final Logger LOG = LoggerFactory.getLogger(PlanificateurExpiration.class);

	private final CommandeService commandeService;

	public PlanificateurExpiration(CommandeService commandeService) {
		this.commandeService = commandeService;
	}

	/** fixedDelay : le passage suivant part 10 s après la fin du précédent, jamais deux passages en même temps. */
	@Scheduled(fixedDelay = 10_000)
	public void executer() {
		int expirees = 0;
		for (Long commandeId : commandeService.idsCommandesExpirees()) {
			try {
				if (commandeService.expirer(commandeId)) {
					expirees++;
				}
			} catch (OptimisticLockingFailureException e) {
				// Confirmée ou annulée au même instant par le client : cas normal, sa décision l'emporte.
				LOG.info("Commande {} modifiée pendant son expiration : laissée telle quelle", commandeId);
			} catch (Exception e) {
				// Une ligne par passage (sinon une commande en échec répéterait une stack trace toutes les 10 s) ;
				// la trace complète reste disponible en DEBUG.
				LOG.warn("Expiration de la commande {} impossible : {}", commandeId, e.toString());
				LOG.debug("Détail de l'échec d'expiration de la commande {}", commandeId, e);
			}
		}
		if (expirees > 0) {
			LOG.info("{} commande(s) expirée(s), stock rendu", expirees);
		}
	}
}
