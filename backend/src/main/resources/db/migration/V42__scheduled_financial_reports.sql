CREATE TABLE report_schedule (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL REFERENCES organization(id),
    user_id UUID NOT NULL REFERENCES app_user(id),
    frequency TEXT NOT NULL CHECK (frequency IN ('WEEKLY','MONTHLY','YEARLY')),
    file_format TEXT NOT NULL CHECK (file_format IN ('PDF','XLSX','CSV')),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    next_run_at TIMESTAMPTZ NOT NULL,
    last_run_at TIMESTAMPTZ,
    last_period_key TEXT,
    last_error TEXT CHECK (last_error IS NULL OR length(last_error) <= 500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (organization_id, user_id)
);
CREATE INDEX idx_report_schedule_due ON report_schedule(organization_id, next_run_at) WHERE enabled;
ALTER TABLE report_schedule ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON report_schedule
    USING (organization_id=app_current_tenant()) WITH CHECK (organization_id=app_current_tenant());

DO $$
DECLARE app_role text := coalesce(current_setting('app.db_role', true), 'mbotaay_app');
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname=app_role) THEN
        EXECUTE format('GRANT SELECT, INSERT, UPDATE ON report_schedule TO %I', app_role);
    END IF;
END $$;
