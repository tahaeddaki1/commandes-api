package com.exemple.commandes.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Horloge de test que l'on fait avancer à la main (CLAUDE.md §8) : les délais de 15 min et de 24 h
 * se testent sans attendre et sans sleep.
 * Les copies créées par withZone partagent le même instant : avancer l'horloge les fait avancer aussi.
 */
public class HorlogeMutable extends Clock {

	private final AtomicReference<Instant> maintenant;
	private final ZoneId zone;

	public HorlogeMutable(Instant depart, ZoneId zone) {
		this(new AtomicReference<>(depart), zone);
	}

	private HorlogeMutable(AtomicReference<Instant> maintenant, ZoneId zone) {
		this.maintenant = maintenant;
		this.zone = zone;
	}

	public void regler(Instant instant) {
		maintenant.set(instant);
	}

	public void avancer(Duration duree) {
		maintenant.updateAndGet(instant -> instant.plus(duree));
	}

	@Override
	public Instant instant() {
		return maintenant.get();
	}

	@Override
	public ZoneId getZone() {
		return zone;
	}

	@Override
	public Clock withZone(ZoneId autreZone) {
		return new HorlogeMutable(maintenant, autreZone);
	}
}
