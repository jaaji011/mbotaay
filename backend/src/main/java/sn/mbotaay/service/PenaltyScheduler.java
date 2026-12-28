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
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.security.Role;
import sn.mbotaay.tenant.TenantContext;

/**
 * Tâche planifiée : calcule chaque nuit (par défaut 02:00, heure de Dakar) les pénalités de TOUTES les associations actives.
 * Une association à la fois, chacune dans son propre contexte tenant et sa propre transaction : l'échec de l'une n'arrête
 * pas les autres. Désactivable avec PENALTIES_CRON=- . Chaque exécution est idempotente.
 */
@Component
public class PenaltyScheduler {

    private static final Logger log = LoggerFactory.getLogger(PenaltyScheduler.class);
    private static final ZoneId DAKAR = ZoneId.of("Africa/Dakar");

    private final PenaltyService service;
    private final EntityManager em;
    private final TransactionTemplate tx;

    public PenaltyScheduler(PenaltyService service, EntityManager em, PlatformTransactionManager txManager) {
        this.service = service;
        this.em = em;
        this.tx = new TransactionTemplate(txManager);
    }

    @Scheduled(cron = "${app.penalties.cron:0 0 2 * * *}", zone = "Africa/Dakar")
    public void nightlyRun() {
        runAll(LocalDate.now(DAKAR));
    }

    /** @return le nombre de pénalités créées ou rafraîchies, toutes associations confondues */
    @SuppressWarnings("unchecked")
    public int runAll(LocalDate today) {
        List<UUID> orgs;
        TenantContext.set(null, true);   // lecture de la liste des associations (réservée au contexte plateforme)
        try {
            orgs = tx.execute(s -> ((List<Object>) em.createNativeQuery("select id from organization where status = 'ACTIVE'").getResultList())
                    .stream().map(o -> UUID.fromString(o.toString())).toList());
        } finally {
            TenantContext.clear();
        }
        int total = 0;
        for (UUID org : orgs == null ? List.<UUID>of() : orgs) {
            TenantContext.set(org, false);
            try {
                // Acteur « système » : pas d'utilisateur (le journal d'audit l'accepte)
                var r = service.computeForCurrentTenant(today, new AuthPrincipal(null, org, Role.ORG_ADMIN));
                total += r.created() + r.refreshed();
            } catch (RuntimeException e) {
                log.error("Calcul des pénalités en échec pour l'association {} : {}", org, e.getMessage());
            } finally {
                TenantContext.clear();
            }
        }
        log.info("Pénalités calculées au {} : {} création(s) ou mise(s) à jour sur {} association(s)", today, total, orgs == null ? 0 : orgs.size());
        return total;
    }
}
