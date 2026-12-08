package com.exemple.commandes.repository;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.exemple.commandes.domain.Commande;
import com.exemple.commandes.domain.StatutCommande;

public interface CommandeRepository extends JpaRepository<Commande, Long> {

	/**
	 * Commandes d'un client, de la plus récente à la plus ancienne (spécification §5.3, index idx_commande_client).
	 * À date égale, la plus récemment créée (id le plus grand) vient d'abord : l'ordre reste stable.
	 * Les lignes sont chargées dans la même requête, pour éviter une requête par commande.
	 */
	@EntityGraph(attributePaths = "lignes")
	List<Commande> findByClientIdOrderByDateCreationDescIdDesc(Long clientId);

	/** Ids des commandes à expirer (spécification §6, index idx_commande_statut_date). */
	@Query("SELECT c.id FROM Commande c WHERE c.statut = :statut AND c.dateCreation <= :limite")
	List<Long> findIdsExpirees(@Param("statut") StatutCommande statut, @Param("limite") LocalDateTime limite);
}
