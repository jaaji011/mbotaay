-- Un catalogue entièrement vidé empêche la création du forfait d'essai.
-- Les prix par défaut reprennent V4 et les forfaits existants restent inchangés.
INSERT INTO subscription_plan (code, name, billing_period, price_xof, max_members, max_tontines)
SELECT seed.code, seed.name, seed.period, seed.price, seed.members, seed.tontines
FROM (VALUES
    ('TRIAL', 'Essai gratuit', 'TRIAL', 0::bigint, 30, 2),
    ('WEEKLY', 'Hebdomadaire', 'WEEKLY', 1000::bigint, 100, 5),
    ('MONTHLY', 'Mensuel', 'MONTHLY', 3500::bigint, 100, 5),
    ('QUARTERLY', 'Trimestriel', 'QUARTERLY', 9500::bigint, 200, 10),
    ('YEARLY', 'Annuel', 'YEARLY', 35000::bigint, NULL::integer, NULL::integer)
) AS seed(code, name, period, price, members, tontines)
WHERE NOT EXISTS (SELECT 1 FROM subscription_plan) OR seed.code = 'TRIAL'
ON CONFLICT (code) DO NOTHING;

-- Répare uniquement les associations actives sans aucun historique.
-- La durée part de leur création pour éviter de prolonger un essai ancien.
INSERT INTO subscription (organization_id, plan_id, status, starts_at, ends_at)
SELECT o.id, p.id,
       CASE WHEN o.created_at + interval '30 days' > now() THEN 'TRIAL' ELSE 'EXPIRED' END,
       o.created_at, o.created_at + interval '30 days'
FROM organization o CROSS JOIN subscription_plan p
WHERE o.status = 'ACTIVE' AND p.code = 'TRIAL' AND p.active
  AND NOT EXISTS (SELECT 1 FROM subscription s WHERE s.organization_id = o.id);
