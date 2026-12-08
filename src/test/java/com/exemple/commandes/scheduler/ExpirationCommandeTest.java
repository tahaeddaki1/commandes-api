package com.exemple.commandes.scheduler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import com.exemple.commandes.service.CommandeService;
import com.exemple.commandes.support.HorlogeMutable;
import com.jayway.jsonpath.JsonPath;

/**
 * Déclencheur d'expiration (spécification §6 et §8) : appelé directement, l'horloge avancée à la main.
 * Commandes du client 3 sur le produit 1 ; le stock est comparé avant / après.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ExpirationCommandeTest {

	private static final Instant DEPART = Instant.parse("2026-12-08T17:00:00Z");
	private static final long PRODUIT = 1;

	/** En heure de Paris : l'expiration doit fonctionner quel que soit le fuseau de l'horloge injectée. */
	@TestConfiguration
	static class Horloge {
		@Bean
		@Primary
		HorlogeMutable horlogeDeTest() {
			return new HorlogeMutable(DEPART, ZoneId.of("Europe/Paris"));
		}
	}

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private HorlogeMutable horloge;

	@Autowired
	private PlanificateurExpiration planificateur;

	@MockitoSpyBean
	private CommandeService commandeService;

	@BeforeEach
	void preparer() {
		horloge.regler(DEPART);
		// Commandes laissées en attente par les tests précédents : expirées ici pour repartir d'un état propre.
		horloge.avancer(Duration.ofDays(1));
		planificateur.executer();
		horloge.regler(DEPART);
	}

	@Test
	void expireUneCommandeEnAttenteDepuis15MinutesEtRendLeStock() throws Exception {
		int stockInitial = stock();
		long id = creerCommande(2);
		horloge.avancer(Duration.ofMinutes(15)); // borne comprise, comme pour la confirmation

		planificateur.executer();

		assertThat(statut(id)).isEqualTo("CANCELLED");
		assertThat(stock()).isEqualTo(stockInitial);
	}

	@Test
	void neTouchePasUneCommandeEnAttenteDepuisMoinsDe15Minutes() throws Exception {
		long id = creerCommande(2);
		int stockReserve = stock();
		horloge.avancer(Duration.ofMinutes(14).plusSeconds(59));

		planificateur.executer();

		assertThat(statut(id)).isEqualTo("PENDING");
		assertThat(stock()).isEqualTo(stockReserve);
	}

	@Test
	void neTouchePasUneCommandeConfirmee() throws Exception {
		long id = creerCommande(2);
		mvc.perform(post("/api/commandes/{id}/confirmer", id)).andExpect(status().isOk());
		int stockReserve = stock();
		horloge.avancer(Duration.ofHours(1));

		planificateur.executer();

		assertThat(statut(id)).isEqualTo("CONFIRMED");
		assertThat(stock()).isEqualTo(stockReserve);
	}

	/** Commande trouvée par la recherche, puis confirmée avant son expiration : expirer la relit et n'y touche pas. */
	@Test
	void expirerRelitLaCommandeEtIgnoreUneCommandeConfirmeeEntreTemps() throws Exception {
		long id = creerCommande(2);
		horloge.avancer(Duration.ofMinutes(14));
		mvc.perform(post("/api/commandes/{id}/confirmer", id)).andExpect(status().isOk());
		int stockReserve = stock();
		horloge.avancer(Duration.ofMinutes(5));

		assertThat(commandeService.expirer(id)).isFalse();

		assertThat(statut(id)).isEqualTo("CONFIRMED");
		assertThat(stock()).isEqualTo(stockReserve);
	}

	/** Appel direct : une commande pas encore expirée ou inconnue est ignorée sans erreur. */
	@Test
	void expirerIgnoreUneCommandeNonExpireeOuInconnue() throws Exception {
		long id = creerCommande(2);
		int stockReserve = stock();
		horloge.avancer(Duration.ofMinutes(14).plusSeconds(59));

		assertThat(commandeService.expirer(id)).isFalse();
		assertThat(commandeService.expirer(999_999L)).isFalse();

		assertThat(statut(id)).isEqualTo("PENDING");
		assertThat(stock()).isEqualTo(stockReserve);
	}

	@Test
	void neRendPasLeStockDeuxFoisSiLeDeclencheurRepasse() throws Exception {
		int stockInitial = stock();
		long id = creerCommande(2);
		horloge.avancer(Duration.ofMinutes(20));

		planificateur.executer();
		planificateur.executer();

		assertThat(statut(id)).isEqualTo("CANCELLED");
		assertThat(stock()).isEqualTo(stockInitial);
	}

	@Test
	void uneErreurSurUneCommandeNEmpechePasDExpirerLesAutres() throws Exception {
		int stockInitial = stock();
		long enEchec = creerCommande(2);
		long suivante = creerCommande(3);
		horloge.avancer(Duration.ofMinutes(15));
		doThrow(new IllegalStateException("panne simulée")).when(commandeService).expirer(enEchec);

		planificateur.executer();

		assertThat(statut(enEchec)).isEqualTo("PENDING");
		assertThat(statut(suivante)).isEqualTo("CANCELLED");
		assertThat(stock()).isEqualTo(stockInitial - 2);
	}

	private long creerCommande(int quantite) throws Exception {
		String reponse = mvc.perform(post("/api/commandes").contentType(MediaType.APPLICATION_JSON).content("""
				{ "clientId": 3, "zoneLivraison": "FRANCE", "lignes": [ { "produitId": %d, "quantite": %d } ] }"""
				.formatted(PRODUIT, quantite)))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(reponse, "$.id")).longValue();
	}

	private int stock() {
		return jdbc.queryForObject("SELECT stock_disponible FROM produit WHERE id_produit = ?", Integer.class, PRODUIT);
	}

	private String statut(long id) {
		return jdbc.queryForObject("SELECT statut FROM commande WHERE id_commande = ?", String.class, id);
	}
}
