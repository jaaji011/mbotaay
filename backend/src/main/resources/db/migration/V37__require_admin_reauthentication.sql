-- Invalide les sessions administrateur antérieures à la double vérification.
UPDATE app_user SET token_version = token_version + 1 WHERE role IN ('ORG_ADMIN', 'PLATFORM_ADMIN');
