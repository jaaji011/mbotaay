-- Offres de départ. Prix indicatifs : à ajuster depuis l'administration plateforme.
INSERT INTO subscription_plan (code, name, billing_period, price_xof, max_members, max_tontines) VALUES
 ('TRIAL',     'Essai gratuit',  'TRIAL',     0,      30,  2),
 ('WEEKLY',    'Hebdomadaire',   'WEEKLY',    1000,   100, 5),
 ('MONTHLY',   'Mensuel',        'MONTHLY',   3500,   100, 5),
 ('QUARTERLY', 'Trimestriel',    'QUARTERLY', 9500,   200, 10),
 ('YEARLY',    'Annuel',         'YEARLY',    35000,  NULL, NULL);
