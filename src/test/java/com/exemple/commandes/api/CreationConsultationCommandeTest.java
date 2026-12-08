package com.exemple.commandes.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

/**
 * Création et consultation des commandes, de la requête HTTP à la base (spécification §5.1 à §5.3, §7 et §8).
 * La base est partagée par les tests de cette classe : les vérifications de stock comparent avant / après.
 * Clients : 3 (VIP) pour les créations, 2 (PREMIUM) pour l'historique, 1 (STANDARD) n'a jamais de commande.
 */
@SpringBootTest
@AutoConfigureMockMvc
class CreationConsultationCommandeTest {

	/**
	 * 17:00 UTC, comme l'horloge de production (ClockConfig). Les nanosecondes sont volontaires : la base ne garde que les microsecondes,
	 * la date renvoyée à la création doit donc déjà être tronquée pour être identique à celle relue ensuite.
	 */
	@TestConfiguration
	static class HorlogeFixe {
		@Bean
		@Primary
		Clock horlogeDeTest() {
			return Clock.fixed(Instant.parse("2026-12-08T17:00:00.123456789Z"), ZoneOffset.UTC);
		}
	}

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	// --- 5.1 Créer ---

	@Test
	void creeLaCommandeCalculeLeTotalEtReserveLeStock() throws Exception {
		int stock2 = stock(2);
		int stock3 = stock(3);

		// VIP : 120,00 + 49,90 = 169,90 → × 0,9 = 152,91 > 100 → × 0,95 = 145,26.
		// Poids 3,000 + 1,200 = 4,2 kg → 5 kg ; FRANCE, 145,26 ≤ 150 → (5 − 1) × 2 = 8. Total 153,26.
		creer("""
				{ "clientId": 3, "zoneLivraison": "FRANCE",
				  "lignes": [ { "produitId": 3, "quantite": 1 }, { "produitId": 2, "quantite": 1 } ] }""")
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", containsString("/api/commandes/")))
				.andExpect(jsonPath("$.clientId").value(3))
				.andExpect(jsonPath("$.statut").value("PENDING"))
				.andExpect(jsonPath("$.zoneLivraison").value("FRANCE"))
				.andExpect(jsonPath("$.dateCreation").value("2026-12-08T17:00:00.123456Z"))
				.andExpect(jsonPath("$.montantTotal").value(153.26))
				.andExpect(jsonPath("$.lignes", hasSize(2)))
				.andExpect(jsonPath("$.lignes[?(@.produitId == 2)].prixUnitaire").value(49.90))
				.andExpect(jsonPath("$.lignes[?(@.produitId == 2)].poidsUnitaire").value(1.2))
				.andExpect(jsonPath("$.version").doesNotExist());

		assertThat(stock(2)).isEqualTo(stock2 - 1);
		assertThat(stock(3)).isEqualTo(stock3 - 1);
	}

	@Test
	void fusionneLesLignesDuMemeProduit() throws Exception {
		int stock1 = stock(1);

		creer("""
				{ "clientId": 3, "zoneLivraison": "EUROPE",
				  "lignes": [ { "produitId": 1, "quantite": 2 }, { "produitId": 1, "quantite": 3 } ] }""")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.lignes", hasSize(1)))
				.andExpect(jsonPath("$.lignes[0].quantite").value(5));

		assertThat(stock(1)).isEqualTo(stock1 - 5);
	}

	@Test
	void refuseLeStockInsuffisantSansToucherAAucunStock() throws Exception {
		int stock1 = stock(1);
		int stock5 = stock(5);
		int nbCommandes = nombreDeCommandes();

		// La ligne du produit 1 est réservable, celle du produit 5 non : tout doit être annulé.
		creer("""
				{ "clientId": 1, "zoneLivraison": "FRANCE",
				  "lignes": [ { "produitId": 1, "quantite": 1 }, { "produitId": 5, "quantite": %d } ] }"""
				.formatted(stock5 + 1))
				.andExpect(status().isConflict())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.detail").value(
						"Stock insuffisant pour le produit 5 : %d demandés, %d disponible%s"
								.formatted(stock5 + 1, stock5, stock5 > 1 ? "s" : "")));

		assertThat(stock(1)).isEqualTo(stock1);
		assertThat(stock(5)).isEqualTo(stock5);
		assertThat(nombreDeCommandes()).isEqualTo(nbCommandes);
	}

	@Test
	void renvoie404PourUnClientInconnu() throws Exception {
		creer("""
				{ "clientId": 99, "zoneLivraison": "FRANCE", "lignes": [ { "produitId": 1, "quantite": 1 } ] }""")
				.andExpect(status().isNotFound())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.detail").value("Client 99 introuvable"));
	}

	@Test
	void renvoie404AvecLaListeDesProduitsInconnus() throws Exception {
		creer("""
				{ "clientId": 3, "zoneLivraison": "FRANCE",
				  "lignes": [ { "produitId": 99, "quantite": 1 }, { "produitId": 1, "quantite": 1 }, { "produitId": 98, "quantite": 1 } ] }""")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.detail").value("Produits introuvables : 98, 99"));
	}

	@Test
	void renvoie400PourUneRequeteInvalide() throws Exception {
		creer("""
				{ "clientId": 3, "zoneLivraison": "FRANCE", "lignes": [] }""")
				.andExpect(status().isBadRequest())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.detail").value(containsString("lignes")));

		creer("""
				{ "clientId": 3, "zoneLivraison": "FRANCE", "lignes": [ { "produitId": 1, "quantite": 0 } ] }""")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value(containsString("lignes[0].quantite")));

		creer("""
				{ "zoneLivraison": "FRANCE", "lignes": [ { "quantite": 1 } ] }""")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value(containsString("clientId")))
				.andExpect(jsonPath("$.detail").value(containsString("lignes[0].produitId")));
	}

	@Test
	void renvoie400PourUneZoneInconnueOuUnJsonInvalide() throws Exception {
		creer("""
				{ "clientId": 3, "zoneLivraison": "MARS", "lignes": [ { "produitId": 1, "quantite": 1 } ] }""")
				.andExpect(status().isBadRequest())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.detail").value(
						"Valeur invalide pour le champ zoneLivraison (valeurs acceptées : FRANCE, EUROPE, MONDE)"));

		creer("""
				{ "clientId": 3, "zoneLivraison": "FRANCE", "lignes": [ { "produitId": 1, "quantite": "abc" } ] }""")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value("Valeur invalide pour le champ lignes[0].quantite"));

		creer("{ pas du json")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value("Corps de requête illisible : JSON invalide"));

		// JSON valide, mais nombre trop grand pour le champ : le champ doit être nommé.
		creer("""
				{ "clientId": 3, "zoneLivraison": "FRANCE", "lignes": [ { "produitId": 1, "quantite": 3000000000 } ] }""")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value("Valeur invalide pour le champ lignes[0].quantite"));

		creer("")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value("Corps de requête absent"));
	}

	@Test
	void refuseEn409DesLignesFusionneesDepassantLaCapaciteDUnEntier() throws Exception {
		int stock1 = stock(1);

		// 2 147 483 647 + 2 dépasse Integer.MAX_VALUE : aucun stock ne peut suffire.
		creer("""
				{ "clientId": 3, "zoneLivraison": "FRANCE",
				  "lignes": [ { "produitId": 1, "quantite": 2147483647 }, { "produitId": 1, "quantite": 2 } ] }""")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.detail").value(
						"Stock insuffisant pour le produit 1 : 2147483649 demandés, %d disponibles".formatted(stock1)));

		assertThat(stock(1)).isEqualTo(stock1);
	}

	// --- Erreurs Spring MVC standard : bon code 4xx, titre et detail en français ---

	@Test
	void renvoie405EnFrancaisPourUneMethodeNonSupportee() throws Exception {
		mvc.perform(delete("/api/commandes/{id}", 1))
				.andExpect(status().isMethodNotAllowed())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.title").value("Méthode non autorisée"))
				.andExpect(jsonPath("$.detail").value("Méthode DELETE non autorisée sur cette adresse (acceptée : GET)"));
	}

	@Test
	void renvoie404EnFrancaisPourUneAdresseInconnue() throws Exception {
		mvc.perform(get("/api/inconnu"))
				.andExpect(status().isNotFound())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.title").value("Ressource introuvable"))
				.andExpect(jsonPath("$.detail").value("Adresse inconnue : /api/inconnu"));
	}

	@Test
	void renvoie415EnFrancaisPourUnCorpsQuiNEstPasDuJson() throws Exception {
		mvc.perform(post("/api/commandes").contentType(MediaType.TEXT_PLAIN).content("bonjour"))
				.andExpect(status().isUnsupportedMediaType())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.title").value("Type de contenu non supporté"))
				.andExpect(jsonPath("$.detail").value("Type de contenu text/plain non supporté : envoyer application/json"));
	}

	// --- 5.2 Consulter ---

	@Test
	void consulteUneCommande() throws Exception {
		long id = creerEtLireId(3);

		mvc.perform(get("/api/commandes/{id}", id))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id))
				.andExpect(jsonPath("$.clientId").value(3))
				.andExpect(jsonPath("$.dateCreation").value("2026-12-08T17:00:00.123456Z"))
				.andExpect(jsonPath("$.lignes", hasSize(1)));
	}

	@Test
	void renvoie400PourUnIdNonNumerique() throws Exception {
		mvc.perform(get("/api/commandes/{id}", "abc"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.title").value("Requête invalide"))
				.andExpect(jsonPath("$.detail").value("Paramètre id invalide : abc"));

		// La valeur renvoyée au client est tronquée : pas d'écho illimité de son texte.
		mvc.perform(get("/api/commandes/{id}", "x".repeat(500)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value("Paramètre id invalide : " + "x".repeat(50) + "…"));
	}

	@Test
	void renvoie406EnFrancaisSiLeClientRefuseLeJson() throws Exception {
		long id = creerEtLireId(3);

		mvc.perform(get("/api/commandes/{id}", id).accept(MediaType.APPLICATION_XML))
				.andExpect(status().isNotAcceptable())
				.andExpect(jsonPath("$.title").value("Format de réponse non disponible"))
				.andExpect(jsonPath("$.detail").value("Format de réponse non disponible : accepter application/json"));
	}

	@Test
	void renvoie404PourUneCommandeInconnue() throws Exception {
		mvc.perform(get("/api/commandes/{id}", 999_999))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.detail").value("Commande 999999 introuvable"));
	}

	// --- 5.3 Lister ---

	@Test
	void listeLesCommandesDuClientDeLaPlusRecenteALaPlusAncienne() throws Exception {
		long premiere = creerEtLireId(2);
		long seconde = creerEtLireId(2);

		// Horloge fixe : même date de création, donc la dernière créée vient en premier.
		mvc.perform(get("/api/clients/{clientId}/commandes", 2))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].id").value(seconde))
				.andExpect(jsonPath("$[1].id").value(premiere))
				.andExpect(jsonPath("$[0].lignes", hasSize(1)));
	}

	@Test
	void renvoieUneListeVidePourUnClientSansCommande() throws Exception {
		mvc.perform(get("/api/clients/{clientId}/commandes", 1))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(0)));
	}

	@Test
	void renvoie404PourLesCommandesDUnClientInconnu() throws Exception {
		mvc.perform(get("/api/clients/{clientId}/commandes", 99))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.detail").value("Client 99 introuvable"));
	}

	// --- Outils ---

	private ResultActions creer(String json) throws Exception {
		return mvc.perform(post("/api/commandes").contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private long creerEtLireId(long clientId) throws Exception {
		String reponse = creer("""
				{ "clientId": %d, "zoneLivraison": "MONDE", "lignes": [ { "produitId": 4, "quantite": 1 } ] }"""
				.formatted(clientId))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(reponse, "$.id")).longValue();
	}

	private int stock(long produitId) {
		return jdbc.queryForObject("SELECT stock_disponible FROM produit WHERE id_produit = ?", Integer.class, produitId);
	}

	private int nombreDeCommandes() {
		return jdbc.queryForObject("SELECT COUNT(*) FROM commande", Integer.class);
	}
}
