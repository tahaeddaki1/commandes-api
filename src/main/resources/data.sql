-- Données de départ (spécification §3) : un client de chaque statut,
-- des produits de prix et de poids variés, dont un avec un stock faible.
INSERT INTO client (id_client, statut_client) VALUES
  (1, 'STANDARD'),
  (2, 'PREMIUM'),
  (3, 'VIP');

INSERT INTO produit (id_produit, prix_unitaire, poids_unitaire, stock_disponible) VALUES
  (1,  25.00,  0.500, 100),
  (2,  49.90,  1.200,  50),
  (3, 120.00,  3.000,  20),
  (4,   8.50,  0.150, 200),
  (5, 300.00, 12.500,   2); -- stock faible
