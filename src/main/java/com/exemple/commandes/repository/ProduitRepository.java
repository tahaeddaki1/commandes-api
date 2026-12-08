package com.exemple.commandes.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.exemple.commandes.domain.Produit;

public interface ProduitRepository extends JpaRepository<Produit, Long> {

	/**
	 * Réserve la quantité en une seule requête atomique (spécification §5.1) : la condition
	 * {@code stock_disponible >= q} empêche deux commandes simultanées de vendre le même stock.
	 * <p>
	 * Requête en masse : elle ne met pas à jour les {@code Produit} déjà chargés dans la transaction.
	 * Après l'appel, ne pas lire {@code getStockDisponible()} sur ces objets : relire le stock en base.
	 *
	 * @return 1 si la réservation a eu lieu, 0 si le stock est insuffisant
	 */
	@Modifying
	@Query("UPDATE Produit p SET p.stockDisponible = p.stockDisponible - :quantite "
			+ "WHERE p.id = :id AND p.stockDisponible >= :quantite")
	int reserverStock(@Param("id") Long id, @Param("quantite") int quantite);

	/** Stock lu en base (et non dans un {@code Produit} déjà chargé, périmé après reserverStock). */
	@Query("SELECT p.stockDisponible FROM Produit p WHERE p.id = :id")
	int lireStockDisponible(@Param("id") Long id);

	/** Rend la quantité au stock (annulation, expiration ; spécification §5.4, §5.5 et §6). */
	@Modifying
	@Query("UPDATE Produit p SET p.stockDisponible = p.stockDisponible + :quantite WHERE p.id = :id")
	int libererStock(@Param("id") Long id, @Param("quantite") int quantite);
}
