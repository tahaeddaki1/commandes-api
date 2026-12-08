package com.exemple.commandes.api;

import java.net.URI;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.exemple.commandes.service.CommandeService;
import com.exemple.commandes.service.dto.CommandeReponse;
import com.exemple.commandes.service.dto.CreerCommandeRequete;

import jakarta.validation.Valid;

/** Endpoints des commandes (spécification §5). Aucune logique ici : validation, appel au service, code HTTP. */
@RestController
@RequestMapping("/api")
public class CommandeController {

	private final CommandeService commandeService;

	public CommandeController(CommandeService commandeService) {
		this.commandeService = commandeService;
	}

	@PostMapping("/commandes")
	public ResponseEntity<CommandeReponse> creer(@Valid @RequestBody CreerCommandeRequete requete) {
		CommandeReponse commande = commandeService.creer(requete);
		return ResponseEntity.created(URI.create("/api/commandes/" + commande.id())).body(commande);
	}

	@GetMapping("/commandes/{id}")
	public CommandeReponse consulter(@PathVariable Long id) {
		return commandeService.consulter(id);
	}

	@PostMapping("/commandes/{id}/confirmer")
	public CommandeReponse confirmer(@PathVariable Long id) {
		return commandeService.confirmer(id);
	}

	@PostMapping("/commandes/{id}/annuler")
	public CommandeReponse annuler(@PathVariable Long id) {
		return commandeService.annuler(id);
	}

	@GetMapping("/clients/{clientId}/commandes")
	public List<CommandeReponse> listerParClient(@PathVariable Long clientId) {
		return commandeService.listerParClient(clientId);
	}
}
