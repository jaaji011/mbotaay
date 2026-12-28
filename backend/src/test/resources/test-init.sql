-- Exécuté par Testcontainers avant Flyway : rôle applicatif soumis à la RLS.
CREATE ROLE mbotaay_app LOGIN PASSWORD 'app-test-password'
    NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
GRANT CONNECT ON DATABASE mbotaay_validation TO mbotaay_app;
GRANT USAGE ON SCHEMA public TO mbotaay_app;
ALTER DATABASE mbotaay_validation SET app.db_role = 'mbotaay_app';
