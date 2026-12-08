package com.exemple.commandes.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.exemple.commandes.repository.CommandeRepository;
import com.exemple.commandes.service.CommandeService;
import com.exemple.commandes.support.HorlogeMutable;
import com.jayway.jsonpath.JsonPath;

/**
 * Confirmation et annulation (spécification §5.4, §5.5, §7 et §8), avec une horloge que l'on fait avancer.
 * Chaque test crée sa propre commande (produit 4, client 3) et compare le stock avant / après.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ConfirmationAnnulationCommandeTest {

	private static final Instant DEPART = Instant.parse("2026-12-08T17:00:00Z");
	private static final long PRODUIT = 4;
	private static final int QUANTITE = 3;

	/**
	 * Volontairement en heure de Paris (et non en UTC comme la production) : la date renvoyée doit rester
	 * l'instant réel en UTC, quel que soit le fuseau de l'horloge injectée.
	 */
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
	private CommandeService commandeService;

	@Autowired
	private CommandeRepository commandeRepository;

	@Autowired
	private PlatformTransactionManager transactions;

	@BeforeEach
	void remettreLHorlogeADepart() {
		horloge.regler(DEPART);
	}

	// --- 5.4 Confirmer ---

	@Test
	void confirmeDansLes15MinutesSansToucherAuStock() throws Exception {
		long id = creerCommande();
		int stockApresCreation = stock();
		horloge.avancer(Duration.ofMinutes(14).plusSeconds(59));

		confirmer(id)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.statut").value("CONFIRMED"))
				.andExpect(jsonPath("$.dateCreation").value("2026-12-08T17:00:00Z")); // DEPART, en UTC

		assertThat(statutEnBase(id)).isEqualTo("CONFIRMED");
		assertThat(stock()).isEqualTo(stockApresCreation);
	}

	@Test
	void refuseLaConfirmationApres15MinutesAnnuleEtRendLeStock() throws Exception {
		int stockInitial = stock();
		long id = creerCommande();
		horloge.avancer(Duration.ofMinutes(15)); // pile 15 min : déjà expirée (>=)

		confirmer(id)
				.andExpect(status().isConflict())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.detail").value(
						"Réservation expirée : la commande " + id + " n'a pas été confirmée dans les 15 minutes ; "
								+ "elle est annulée et son stock rendu"));

		// noRollbackFor : l'annulation et la libération du stock sont conservées malgré l'erreur.
		assertThat(statutEnBase(id)).isEqualTo("CANCELLED");
		assertThat(stock()).isEqualTo(stockInitial);
	}

	@Test
	void refuseDeConfirmerUneCommandeDejaConfirmeeOuAnnulee() throws Exception {
		long confirmee = creerCommande();
		confirmer(confirmee).andExpect(status().isOk());
		confirmer(confirmee)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.detail").value(
						"La commande " + confirmee + " ne peut pas être confirmée : elle est déjà confirmée"));

		long annulee = creerCommande();
		annuler(annulee).andExpect(status().isOk());
		confirmer(annulee)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.detail").value(
						"La commande " + annulee + " ne peut pas être confirmée : elle est annulée"));
	}

	@Test
	void renvoie404PourConfirmerUneCommandeInconnue() throws Exception {
		confirmer(999_999)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.detail").value("Commande 999999 introuvable"));
	}

	// --- 5.5 Annuler ---

	@Test
	void annuleUneCommandeEnAttenteEtRendLeStock() throws Exception {
		int stockInitial = stock();
		long id = creerCommande();

		annuler(id)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.statut").value("CANCELLED"));

		assertThat(stock()).isEqualTo(stockInitial);
	}

	@Test
	void annuleUneCommandeConfirmeeEtRendLeStock() throws Exception {
		int stockInitial = stock();
		long id = creerCommande();
		confirmer(id).andExpect(status().isOk());
		horloge.avancer(Duration.ofHours(23).plusMinutes(59).plusSeconds(59));

		annuler(id)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.statut").value("CANCELLED"));

		assertThat(stock()).isEqualTo(stockInitial);
	}

	@Test
	void refuseLAnnulationApres24HeuresSansRienModifier() throws Exception {
		long id = creerCommande();
		confirmer(id).andExpect(status().isOk());
		int stockAvant = stock();
		horloge.avancer(Duration.ofHours(24)); // pile 24 h : trop tard (>=)

		annuler(id)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.detail").value(
						"La commande " + id + " ne peut plus être annulée : délai de 24 heures dépassé"));

		assertThat(statutEnBase(id)).isEqualTo("CONFIRMED");
		assertThat(stock()).isEqualTo(stockAvant);
	}

	@Test
	void refuseDAnnulerDeuxFoisSansRendreLeStockDeuxFois() throws Exception {
		long id = creerCommande();
		annuler(id).andExpect(status().isOk());
		int stockApresAnnulation = stock();

		annuler(id)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.detail").value("La commande " + id + " est déjà annulée"));

		assertThat(stock()).isEqualTo(stockApresAnnulation);
	}

	@Test
	void renvoie404PourAnnulerUneCommandeInconnue() throws Exception {
		annuler(999_999).andExpect(status().isNotFound());
	}

	// --- @Version : deux modifications concurrentes ---

	/**
	 * Annulation fondée sur une lecture périmée : une confirmation est passée entre-temps. Le conflit @Version
	 * doit tout annuler, y compris la libération du stock (sinon la commande confirmée perdrait sa réservation).
	 */
	@Test
	void annulerSurUneLecturePerimeeEchoueSansRendreLeStock() throws Exception {
		long id = creerCommande();
		int stockReserve = stock();

		assertThatThrownBy(() -> transactionPerimee(id, () -> commandeService.confirmer(id), () -> commandeService.annuler(id)))
				.isInstanceOf(ObjectOptimisticLockingFailureException.class);

		assertThat(statutEnBase(id)).isEqualTo("CONFIRMED");
		assertThat(stock()).isEqualTo(stockReserve);
	}

	/**
	 * Confirmation tardive fondée sur une lecture périmée : une annulation a déjà rendu le stock. Le conflit
	 * doit annuler la seconde libération, que noRollbackFor aurait sinon conservée (stock rendu deux fois).
	 */
	@Test
	void confirmerTardivementSurUneLecturePerimeeNeRendPasLeStockDeuxFois() throws Exception {
		int stockInitial = stock();
		long id = creerCommande();

		assertThatThrownBy(() -> transactionPerimee(id, () -> commandeService.annuler(id), () -> {
			horloge.avancer(Duration.ofMinutes(15));
			commandeService.confirmer(id);
		})).isInstanceOf(ObjectOptimisticLockingFailureException.class);

		assertThat(statutEnBase(id)).isEqualTo("CANCELLED");
		assertThat(stock()).isEqualTo(stockInitial);
	}

	/**
	 * Confirmation dans les délais fondée sur une lecture périmée : une annulation a déjà rendu le stock.
	 * Le conflit doit apparaître dans la méthode (pas seulement au commit) et laisser la commande annulée.
	 */
	@Test
	void confirmerSurUneLecturePerimeeEchoueEtLaisseLaCommandeAnnulee() throws Exception {
		int stockInitial = stock();
		long id = creerCommande();

		assertThatThrownBy(() -> transactionPerimee(id, () -> commandeService.annuler(id), () -> commandeService.confirmer(id)))
				.isInstanceOf(ObjectOptimisticLockingFailureException.class)
				.hasStackTraceContaining("CommandeService.confirmer");

		assertThat(statutEnBase(id)).isEqualTo("CANCELLED");
		assertThat(stock()).isEqualTo(stockInitial);
	}

	/**
	 * Lit la commande dans une transaction (version 0), fait passer {@code concurrente} dans une transaction
	 * séparée qui valide (version 1), puis exécute {@code perimee} dans la première transaction, sur la lecture
	 * périmée gardée en cache par JPA.
	 */
	/**
	 * Expiration (déclencheur, spécification §6) fondée sur une lecture périmée : le client a annulé entre-temps
	 * et le stock est déjà rendu. Le conflit @Version doit éclater dans expirer et annuler tout, stock compris.
	 */
	@Test
	void expirerSurUneLecturePerimeeEchoueSansRendreLeStockDeuxFois() throws Exception {
		int stockInitial = stock();
		long id = creerCommande();
		horloge.avancer(Duration.ofMinutes(15));

		assertThatThrownBy(() -> transactionPerimee(id, () -> commandeService.annuler(id), () -> commandeService.expirer(id)))
				.isInstanceOf(ObjectOptimisticLockingFailureException.class)
				.hasStackTraceContaining("CommandeService.expirer");

		assertThat(statutEnBase(id)).isEqualTo("CANCELLED");
		assertThat(stock()).isEqualTo(stockInitial);
	}

	private void transactionPerimee(long id, Runnable concurrente, Runnable perimee) {
		TransactionTemplate premiere = new TransactionTemplate(transactions);
		TransactionTemplate seconde = new TransactionTemplate(transactions);
		seconde.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		premiere.executeWithoutResult(etat -> {
			commandeRepository.findById(id).orElseThrow();
			seconde.executeWithoutResult(e -> concurrente.run());
			perimee.run();
		});
	}

	// --- Outils ---

	private long creerCommande() throws Exception {
		String reponse = mvc.perform(post("/api/commandes").contentType(MediaType.APPLICATION_JSON).content("""
				{ "clientId": 3, "zoneLivraison": "FRANCE", "lignes": [ { "produitId": %d, "quantite": %d } ] }"""
				.formatted(PRODUIT, QUANTITE)))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(reponse, "$.id")).longValue();
	}

	private ResultActions confirmer(long id) throws Exception {
		return mvc.perform(post("/api/commandes/{id}/confirmer", id));
	}

	private ResultActions annuler(long id) throws Exception {
		return mvc.perform(post("/api/commandes/{id}/annuler", id));
	}

	private int stock() {
		return jdbc.queryForObject("SELECT stock_disponible FROM produit WHERE id_produit = ?", Integer.class, PRODUIT);
	}

	private String statutEnBase(long id) {
		return jdbc.queryForObject("SELECT statut FROM commande WHERE id_commande = ?", String.class, id);
	}
}
