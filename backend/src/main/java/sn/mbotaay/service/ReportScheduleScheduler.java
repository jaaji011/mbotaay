package sn.mbotaay.service;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import sn.mbotaay.tenant.TenantContext;

@Component
public class ReportScheduleScheduler {
    private static final Logger log=LoggerFactory.getLogger(ReportScheduleScheduler.class);
    private final ReportScheduleProcessor processor; private final EntityManager em; private final TransactionTemplate tx;
    public ReportScheduleScheduler(ReportScheduleProcessor processor,EntityManager em,PlatformTransactionManager manager) {
        this.processor=processor;this.em=em;this.tx=new TransactionTemplate(manager);
    }
    @Scheduled(cron="${app.reports.schedule-cron:0 */15 * * * *}",zone="Africa/Dakar")
    public void dispatch() {
        List<UUID> orgs;
        TenantContext.set(null,true);
        try { orgs=tx.execute(status->((List<?>)em.createNativeQuery("select id from organization where status='ACTIVE'").getResultList())
                .stream().map(v->UUID.fromString(v.toString())).toList()); }
        finally { TenantContext.clear(); }
        for(UUID org:orgs==null?List.<UUID>of():orgs) { TenantContext.set(org,false); try { processor.processTenant(); }
            catch(RuntimeException e) { log.error("Échec du rapport planifié pour l'association {} : {}",org,e.getMessage()); }
            finally { TenantContext.clear(); } }
    }
}
