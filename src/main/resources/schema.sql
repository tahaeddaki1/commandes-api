CREATE TABLE client (
  id_client BIGINT PRIMARY KEY,
  statut_client VARCHAR(10) NOT NULL CHECK (statut_client IN ('STANDARD','PREMIUM','VIP'))
);
CREATE TABLE produit (
  id_produit BIGINT PRIMARY KEY,
  prix_unitaire DECIMAL(10,2) NOT NULL CHECK (prix_unitaire >= 0),
  poids_unitaire DECIMAL(10,3) NOT NULL CHECK (poids_unitaire >= 0),
  stock_disponible INT NOT NULL CHECK (stock_disponible >= 0)
);
CREATE TABLE commande (
  id_commande BIGINT AUTO_INCREMENT PRIMARY KEY,
  date_creation TIMESTAMP NOT NULL,
  statut VARCHAR(10) NOT NULL CHECK (statut IN ('PENDING','CONFIRMED','CANCELLED')),
  zone_livraison VARCHAR(10) NOT NULL CHECK (zone_livraison IN ('FRANCE','EUROPE','MONDE')),
  montant_total DECIMAL(10,2) NOT NULL CHECK (montant_total >= 0),
  version INT NOT NULL DEFAULT 0,
  id_client BIGINT NOT NULL REFERENCES client(id_client)
);
CREATE TABLE ligne_commande (
  id_commande BIGINT NOT NULL REFERENCES commande(id_commande),
  id_produit BIGINT NOT NULL REFERENCES produit(id_produit),
  quantite INT NOT NULL CHECK (quantite > 0),
  prix_unitaire DECIMAL(10,2) NOT NULL,
  poids_unitaire DECIMAL(10,3) NOT NULL,
  PRIMARY KEY (id_commande, id_produit)
);
CREATE INDEX idx_commande_client ON commande(id_client);
CREATE INDEX idx_commande_statut_date ON commande(statut, date_creation);
