package sn.mbotaay.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import jakarta.persistence.EntityManager;
import sn.mbotaay.tenant.TenantContext;

/** Une exécution quotidienne indépendante pour chaque association. */
@Component
public class InstallmentReminderScheduler {
    private static final Logger log = LoggerFactory.getLogger(InstallmentReminderScheduler.class);
    private static final ZoneId DAKAR = ZoneId.of("Africa/Dakar");
    private final InstallmentReminderService reminders;
    private final EntityManager em;
    private final TransactionTemplate tx;

    public InstallmentReminderScheduler(InstallmentReminderService reminders, EntityManager em, PlatformTransactionManager manager) {
        this.reminders = reminders; this.em = em; this.tx = new TransactionTemplate(manager);
    }

    @Scheduled(cron = "${app.reminders.cron:0 0 8 * * *}", zone = "Africa/Dakar")
    public void dailyRun() { runAll(LocalDate.now(DAKAR)); }

    @SuppressWarnings("unchecked")
    public int runAll(LocalDate today) {
        List<UUID> orgs;
        TenantContext.set(null, true);
        try {
            orgs = tx.execute(status -> ((List<Object>) em.createNativeQuery("select id from organization where status='ACTIVE'").getResultList())
                    .stream().map(value -> UUID.fromString(value.toString())).toList());
        } finally { TenantContext.clear(); }
        int total = 0;
        for (UUID org : orgs == null ? List.<UUID>of() : orgs) {
            TenantContext.set(org, false);
            try { total += reminders.remindForCurrentTenant(today); }
            catch (RuntimeException e) { log.error("Rappels d'échéances en échec pour l'association {} : {}", org, e.getMessage()); }
            finally { TenantContext.clear(); }
        }
        log.info("Rappels d'échéances traités au {} : {} notification(s)", today, total);
        return total;
    }
}
