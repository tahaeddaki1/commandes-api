package com.exemple.commandes.api;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import com.exemple.commandes.domain.ClientIntrouvableException;
import com.exemple.commandes.domain.CommandeIntrouvableException;
import com.exemple.commandes.domain.DelaiAnnulationDepasseException;
import com.exemple.commandes.domain.ProduitIntrouvableException;
import com.exemple.commandes.domain.ReservationExpireeException;
import com.exemple.commandes.domain.StockInsuffisantException;
import com.exemple.commandes.domain.TransitionInterditeException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.MismatchedInputException;

/**
 * Traduit les erreurs en ProblemDetail (spécification §7) : status, title et un detail lisible, jamais de stack trace.
 * <p>
 * Hérite de ResponseEntityExceptionHandler pour que les erreurs standard de Spring MVC (méthode non supportée,
 * adresse inconnue, id non numérique…) gardent leur code 4xx. Écart assumé avec la spécification §7
 * (« toute autre exception → 500 ») : un 500 ferait croire à une panne alors que c'est la requête qui est fausse.
 * Tous les titres viennent de {@link #titre(HttpStatusCode)}, en français.
 */
@RestControllerAdvice
public class GestionnaireErreurs extends ResponseEntityExceptionHandler {

	private static final Logger LOG = LoggerFactory.getLogger(GestionnaireErreurs.class);

	@ExceptionHandler({ ClientIntrouvableException.class, ProduitIntrouvableException.class,
			CommandeIntrouvableException.class })
	ProblemDetail introuvable(RuntimeException e) {
		return probleme(HttpStatus.NOT_FOUND, e.getMessage());
	}

	@ExceptionHandler({ StockInsuffisantException.class, TransitionInterditeException.class,
			ReservationExpireeException.class, DelaiAnnulationDepasseException.class })
	ProblemDetail conflit(RuntimeException e) {
		return probleme(HttpStatus.CONFLICT, e.getMessage());
	}

	/**
	 * Conflit @Version : deux opérations ont modifié la même commande en même temps (spécification §5.4, §5.5).
	 * Classe parente de Spring (ObjectOptimisticLockingFailureException en hérite) : tout conflit donne 409.
	 */
	@ExceptionHandler(OptimisticLockingFailureException.class)
	ProblemDetail conflitDeVersion(OptimisticLockingFailureException e) {
		return probleme(HttpStatus.CONFLICT,
				"La commande a été modifiée en même temps par une autre opération : relire la commande puis réessayer");
	}

	@ExceptionHandler(Exception.class)
	ProblemDetail erreurInattendue(Exception e) {
		LOG.error("Erreur inattendue", e);
		return probleme(HttpStatus.INTERNAL_SERVER_ERROR, "Une erreur inattendue s'est produite.");
	}

	@Override
	protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e, HttpHeaders headers,
			HttpStatusCode status, WebRequest request) {
		String detail = Stream.concat(
				e.getBindingResult().getFieldErrors().stream()
						.map(erreur -> erreur.getField() + " " + Objects.requireNonNullElse(erreur.getDefaultMessage(), "est invalide")),
				e.getBindingResult().getGlobalErrors().stream()
						.map(erreur -> Objects.requireNonNullElse(erreur.getDefaultMessage(), "Requête invalide")))
				// Tri alphabétique : l'ordre de Bean Validation n'est pas garanti, le message reste ainsi stable.
				.sorted()
				.collect(Collectors.joining(" ; "));
		return ResponseEntity.badRequest().body(probleme(HttpStatus.BAD_REQUEST, detail.isBlank() ? "Requête invalide" : detail));
	}

	/** JSON mal formé, type incorrect (« abc » pour une quantité) ou valeur d'énumération inconnue. */
	@Override
	protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException e, HttpHeaders headers,
			HttpStatusCode status, WebRequest request) {
		String detail;
		if (e.getCause() == null) {
			detail = "Corps de requête absent"; // Aucune erreur Jackson : il n'y avait rien à lire.
		} else if (e.getMostSpecificCause() instanceof JacksonException erreur && !erreur.getPath().isEmpty()) {
			// Toute erreur Jackson qui sait où elle s'est produite : type incorrect, nombre trop grand, énumération…
			detail = "Valeur invalide pour le champ " + chemin(erreur.getPath());
			if (erreur instanceof MismatchedInputException entree && entree.getTargetType() != null
					&& entree.getTargetType().isEnum()) {
				detail += " (valeurs acceptées : " + Arrays.stream(entree.getTargetType().getEnumConstants())
						.map(String::valueOf).collect(Collectors.joining(", ")) + ")";
			}
		} else {
			detail = "Corps de requête illisible : JSON invalide";
		}
		return ResponseEntity.badRequest().body(probleme(HttpStatus.BAD_REQUEST, detail));
	}

	/** Paramètre d'URL du mauvais type, par exemple GET /api/commandes/abc. */
	@Override
	protected ResponseEntity<Object> handleTypeMismatch(TypeMismatchException e, HttpHeaders headers, HttpStatusCode status,
			WebRequest request) {
		return ResponseEntity.badRequest().body(probleme(HttpStatus.BAD_REQUEST,
				"Paramètre " + e.getPropertyName() + " invalide : " + tronquer(String.valueOf(e.getValue()))));
	}

	/** Le texte du client n'est renvoyé que sur 50 caractères au plus. */
	private static String tronquer(String valeur) {
		return valeur.length() <= 50 ? valeur : valeur.substring(0, 50) + "…";
	}

	/**
	 * Point de passage de toutes les autres erreurs standard de Spring MVC : titre en français, et detail en français
	 * pour les cas qu'un client de l'API rencontre vraiment (adresse inconnue, méthode ou format non supportés).
	 * Spring construit le ProblemDetail dans la méthode parente (le corps reçu ici est souvent null) :
	 * on le modifie donc après l'appel. Les en-têtes préparés par Spring (ex. Allow pour un 405) sont conservés.
	 */
	@Override
	protected ResponseEntity<Object> handleExceptionInternal(Exception e, Object body, HttpHeaders headers,
			HttpStatusCode status, WebRequest request) {
		if (status.is5xxServerError()) {
			LOG.error("Erreur inattendue", e); // Panne côté serveur (ex. réponse impossible à sérialiser) : à tracer.
		}
		ResponseEntity<Object> reponse = super.handleExceptionInternal(e, body, headers, status, request);
		if (reponse != null && reponse.getBody() instanceof ProblemDetail probleme) {
			probleme.setTitle(titre(status));
			String detail = switch (e) {
				case NoResourceFoundException erreur -> "Adresse inconnue : /" + erreur.getResourcePath();
				case HttpRequestMethodNotSupportedException erreur -> "Méthode " + erreur.getMethod()
						+ " non autorisée sur cette adresse"
						+ (erreur.getSupportedMethods() == null ? ""
								: " (acceptée : " + String.join(", ", erreur.getSupportedMethods()) + ")");
				case HttpMediaTypeNotSupportedException erreur -> "Type de contenu "
						+ (erreur.getContentType() == null ? "absent"
								: erreur.getContentType().getType() + "/" + erreur.getContentType().getSubtype())
						+ " non supporté : envoyer " + MediaType.APPLICATION_JSON_VALUE;
				case HttpMediaTypeNotAcceptableException erreur ->
					"Format de réponse non disponible : accepter " + MediaType.APPLICATION_JSON_VALUE;
				default -> null;
			};
			if (detail != null) {
				probleme.setDetail(detail);
			}
		}
		return reponse;
	}

	/** Chemin lisible du champ en erreur, par exemple lignes[0].quantite. */
	private static String chemin(List<JacksonException.Reference> references) {
		StringBuilder chemin = new StringBuilder();
		for (JacksonException.Reference reference : references) {
			if (reference.getPropertyName() != null) {
				chemin.append(chemin.isEmpty() ? "" : ".").append(reference.getPropertyName());
			} else if (reference.getIndex() >= 0) {
				chemin.append('[').append(reference.getIndex()).append(']');
			}
		}
		return chemin.toString();
	}

	private static ProblemDetail probleme(HttpStatus status, String detail) {
		ProblemDetail probleme = ProblemDetail.forStatusAndDetail(status, detail);
		probleme.setTitle(titre(status));
		return probleme;
	}

	/** Titre français unique par code HTTP, pour toutes les réponses d'erreur de l'API. */
	private static String titre(HttpStatusCode status) {
		return switch (status.value()) {
			case 400 -> "Requête invalide";
			case 404 -> "Ressource introuvable";
			case 405 -> "Méthode non autorisée";
			case 406 -> "Format de réponse non disponible";
			case 409 -> "Conflit";
			case 415 -> "Type de contenu non supporté";
			case 500 -> "Erreur interne";
			default -> status.is5xxServerError() ? "Erreur interne" : "Erreur de requête";
		};
	}
}
