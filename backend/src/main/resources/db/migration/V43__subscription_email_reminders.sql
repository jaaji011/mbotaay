ALTER TABLE subscription ADD COLUMN trial_reminder_sent_at TIMESTAMPTZ;
ALTER TABLE subscription_invoice ADD COLUMN last_reminder_sent_at TIMESTAMPTZ;
CREATE INDEX idx_subscription_trial_reminder ON subscription(status, ends_at)
    WHERE status = 'TRIAL' AND trial_reminder_sent_at IS NULL;
CREATE INDEX idx_subscription_invoice_reminder ON subscription_invoice(status, due_at, last_reminder_sent_at)
    WHERE status = 'DUE';
