-- Exécuté par Testcontainers au démarrage : crée le rôle applicatif soumis à la RLS.
CREATE ROLE mbotaay_app LOGIN PASSWORD 'app-test-password' NOSUPERUSER NOBYPASSRLS;
