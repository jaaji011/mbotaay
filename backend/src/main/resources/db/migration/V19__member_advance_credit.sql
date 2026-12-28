-- Paiements confirmés dont une partie peut rester en crédit jusqu'à la création de nouvelles échéances.
ALTER TABLE payment ADD COLUMN allocation_recorded BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE payment p SET allocation_recorded=TRUE
 WHERE EXISTS (SELECT 1 FROM payment_allocation a WHERE a.payment_id=p.id);
