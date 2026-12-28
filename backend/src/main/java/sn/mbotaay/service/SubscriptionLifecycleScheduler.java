package sn.mbotaay.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import sn.mbotaay.tenant.TenantContext;

/** Expires les périodes terminées et émet les factures de renouvellement à l'approche de l'échéance. */
@Component
public class SubscriptionLifecycleScheduler {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionLifecycleScheduler.class);
    private final SubscriptionBillingService billing;
    private final SubscriptionReminderService reminders;

    public SubscriptionLifecycleScheduler(SubscriptionBillingService billing,SubscriptionReminderService reminders) { this.billing = billing; this.reminders=reminders; }

    @Scheduled(cron = "${app.billing.lifecycle-cron:0 */15 * * * *}", zone = "Africa/Dakar")
    public void updateLifecycle() {
        TenantContext.set(null, true);
        try {
            int expired = billing.expireSubscriptions();
            int invoices = billing.issueUpcomingRenewalInvoices();
            int emails=reminders.sendDueReminders();
            if (expired > 0 || invoices > 0 || emails > 0) {
                log.info("Cycle d'abonnement : {} expiré(s), {} facture(s) émises, {} rappel(s) e-mail envoyé(s)", expired, invoices, emails);
            }
        } catch (RuntimeException e) {
            log.error("Mise à jour du cycle d'abonnement en échec : {}", e.getMessage());
        } finally {
            TenantContext.clear();
        }
    }
}
