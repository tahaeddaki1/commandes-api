package com.exemple.commandes;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** La planification est activée par config.PlanificationConfig. */
@SpringBootApplication
public class CommandesApiApplication {

	public static void main(String[] args) {
		SpringApplication.run(CommandesApiApplication.class, args);
	}

}
