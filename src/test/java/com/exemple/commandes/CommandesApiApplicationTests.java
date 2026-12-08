package com.exemple.commandes;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/** Squelette : le contexte démarre, la Clock est fournie, schema.sql et data.sql sont chargés (spécification §1 et §3). */
@SpringBootTest
class CommandesApiApplicationTests {

	@Autowired
	private Clock clock;

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void fournitUneClock() {
		assertThat(clock).isNotNull();
	}

	@Test
	void chargeUnClientDeChaqueStatut() {
		assertThat(jdbc.queryForList("SELECT statut_client FROM client ORDER BY id_client", String.class))
				.containsExactly("STANDARD", "PREMIUM", "VIP");
	}

	@Test
	void chargeDesProduitsDontUnAvecStockFaible() {
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM produit", Integer.class)).isGreaterThanOrEqualTo(3);
		assertThat(jdbc.queryForObject("SELECT MIN(stock_disponible) FROM produit", Integer.class)).isLessThanOrEqualTo(5);
	}

	@Test
	void creeLesTablesCommandeEtLigneCommande() {
		assertThat(jdbc.queryForList(
				"SELECT LOWER(table_name) FROM information_schema.tables WHERE LOWER(table_name) IN ('commande', 'ligne_commande')",
				String.class))
				.containsExactlyInAnyOrder("commande", "ligne_commande");
	}
}
