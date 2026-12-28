-- Subscriptions contain bearer-like provider endpoints. They are intentionally reset before changing storage format.
TRUNCATE TABLE web_push_subscription;

ALTER TABLE web_push_subscription
    ADD COLUMN endpoint_hash CHAR(64),
    ADD COLUMN endpoint_ciphertext TEXT,
    ADD COLUMN p256dh_ciphertext TEXT,
    ADD COLUMN auth_secret_ciphertext TEXT;

ALTER TABLE web_push_subscription DROP CONSTRAINT web_push_subscription_organization_id_endpoint_key;
ALTER TABLE web_push_subscription DROP COLUMN endpoint;
ALTER TABLE web_push_subscription DROP COLUMN p256dh;
ALTER TABLE web_push_subscription DROP COLUMN auth_secret;

ALTER TABLE web_push_subscription
    ALTER COLUMN endpoint_hash SET NOT NULL,
    ALTER COLUMN endpoint_ciphertext SET NOT NULL,
    ALTER COLUMN p256dh_ciphertext SET NOT NULL,
    ALTER COLUMN auth_secret_ciphertext SET NOT NULL;
ALTER TABLE web_push_subscription ADD CONSTRAINT uq_web_push_subscription_hash UNIQUE (organization_id, endpoint_hash);
