package com.exemple.commandes.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.exemple.commandes.domain.Client;

public interface ClientRepository extends JpaRepository<Client, Long> {
}
