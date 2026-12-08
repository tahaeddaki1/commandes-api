package com.exemple.commandes.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.exemple.commandes.domain.Client;
import com.exemple.commandes.domain.Commande;
import com.exemple.commandes.domain.LigneCommande;
import com.exemple.commandes.domain.StatutClient;
import com.exemple.commandes.domain.StatutCommande;
import com.exemple.commandes.domain.ZoneLivraison;

import jakarta.persistence.EntityManager;

/**
 * Entités et repositories contre le vrai schema.sql (spécification §3, §5 et §6).
 * ddl-auto=validate : Hibernate refuse de démarrer si une entité ne correspond pas au schéma.
 * Chaque test est annulé à la fin (@DataJpaTest est transactionnel) : data.sql reste intact.
 */
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
class RepositoriesTest {

	private static final LocalDateTime MIDI = LocalDateTime.of(2026, 12, 8, 12, 0);

	@Autowired
	private ClientRepository clients;

	@Autowired
	private ProduitRepository produits;

	@Autowired
	private CommandeRepository commandes;

	@Autowired
	private EntityManager em;

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void litLesClientsEtProduitsDeDataSql() {
		assertThat(clients.findById(3L)).get().extracting(Client::getStatut).isEqualTo(StatutClient.VIP);
		assertThat(produits.findAllById(List.of(1L, 5L, 99L))).hasSize(2);
	}

	@Test
	void reserverStockDecrementeQuandLeStockSuffit() {
		assertThat(produits.reserverStock(5L, 2)).isEqualTo(1);
		assertThat(stockEnBase(5L)).isZero();
	}

	@Test
	void reserverStockNeModifieRienQuandLeStockManque() {
		assertThat(produits.reserverStock(5L, 3)).isZero();
		assertThat(stockEnBase(5L)).isEqualTo(2);
	}

	@Test
	void libererStockRendLaQuantite() {
		assertThat(produits.libererStock(5L, 4)).isEqualTo(1);
		assertThat(stockEnBase(5L)).isEqualTo(6);
	}

	@Test
	void enregistreUneCommandeAvecSesLignesEtSaVersion() {
		Commande commande = commandes.save(nouvelleCommande(1L, MIDI));
		em.flush();
		em.clear();

		Commande relue = commandes.findById(commande.getId()).orElseThrow();
		assertThat(relue.getStatut()).isEqualTo(StatutCommande.PENDING);
		assertThat(relue.getClient().getId()).isEqualTo(1L);
		assertThat(relue.getZoneLivraison()).isEqualTo(ZoneLivraison.FRANCE);
		assertThat(relue.getDateCreation()).isEqualTo(MIDI);
		assertThat(relue.getMontantTotal()).isEqualByComparingTo("103.80");
		assertThat(relue.getVersion()).isZero();
		assertThat(relue.getLignes()).extracting(LigneCommande::getProduitId, LigneCommande::getQuantite)
				.containsExactlyInAnyOrder(tuple(1L, 2), tuple(2L, 1));
		assertThat(relue.getLignes()).filteredOn(l -> l.getProduitId() == 2L).singleElement()
				.satisfies(l -> {
					assertThat(l.getPrixUnitaire()).isEqualByComparingTo("49.90");
					assertThat(l.getPoidsUnitaire()).isEqualByComparingTo("1.200");
				});
	}

	@Test
	void incrementeLaVersionAChaqueModification() {
		Commande commande = commandes.save(nouvelleCommande(1L, MIDI));
		em.flush();
		commande.setStatut(StatutCommande.CONFIRMED);
		em.flush();
		assertThat(commande.getVersion()).isEqualTo(1);
	}

	@Test
	void listeLesCommandesDuClientDeLaPlusRecenteALaPlusAncienne() {
		Commande ancienne = commandes.save(nouvelleCommande(1L, MIDI));
		Commande memeDate = commandes.save(nouvelleCommande(1L, MIDI)); // même date : la dernière créée d'abord
		Commande recente = commandes.save(nouvelleCommande(1L, MIDI.plusHours(1)));
		commandes.save(nouvelleCommande(2L, MIDI));
		em.flush();
		em.clear();

		assertThat(commandes.findByClientIdOrderByDateCreationDescIdDesc(1L)).extracting(Commande::getId)
				.containsExactly(recente.getId(), memeDate.getId(), ancienne.getId());
		assertThat(commandes.findByClientIdOrderByDateCreationDescIdDesc(3L)).isEmpty();
	}

	@Test
	void trouveLesCommandesEnAttenteCreeesAvantLaLimite() {
		LocalDateTime limite = MIDI;
		Commande avant = commandes.save(nouvelleCommande(1L, limite.minusMinutes(1)));
		Commande pile = commandes.save(nouvelleCommande(1L, limite)); // <= : la limite est incluse
		commandes.save(nouvelleCommande(1L, limite.plusSeconds(1)));
		Commande confirmee = nouvelleCommande(1L, limite.minusHours(1));
		confirmee.setStatut(StatutCommande.CONFIRMED);
		commandes.save(confirmee);
		em.flush();

		assertThat(commandes.findIdsExpirees(StatutCommande.PENDING, limite))
				.containsExactlyInAnyOrder(avant.getId(), pile.getId());
	}

	private Commande nouvelleCommande(long clientId, LocalDateTime dateCreation) {
		return new Commande(clients.getReferenceById(clientId), ZoneLivraison.FRANCE, dateCreation, new BigDecimal("103.80"),
				List.of(new LigneCommande(1L, 2, new BigDecimal("25.00"), new BigDecimal("0.500")),
						new LigneCommande(2L, 1, new BigDecimal("49.90"), new BigDecimal("1.200"))));
	}

	private int stockEnBase(long produitId) {
		return jdbc.queryForObject("SELECT stock_disponible FROM produit WHERE id_produit = ?", Integer.class, produitId);
	}
}
