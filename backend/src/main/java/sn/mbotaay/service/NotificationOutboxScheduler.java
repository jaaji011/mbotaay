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

/** Dispatch queue par association, avec verrou indépendant entre instances. */
@Component
public class NotificationOutboxScheduler {
    private static final Logger log=LoggerFactory.getLogger(NotificationOutboxScheduler.class);
    private final NotificationOutboxProcessor processor;private final EntityManager em;private final TransactionTemplate tx;
    public NotificationOutboxScheduler(NotificationOutboxProcessor processor,EntityManager em,PlatformTransactionManager manager){
        this.processor=processor;this.em=em;this.tx=new TransactionTemplate(manager);
    }

    @Scheduled(cron="${app.notifications.outbox-cron:0 * * * * *}",zone="Africa/Dakar")
    public void dispatch(){runAll();}

    @SuppressWarnings("unchecked")
    public int runAll(){
        List<UUID> orgs;
        TenantContext.set(null,true);
        try{orgs=tx.execute(status->((List<Object>)em.createNativeQuery("select id from organization where status='ACTIVE'").getResultList())
                .stream().map(value->UUID.fromString(value.toString())).toList());}
        finally{TenantContext.clear();}
        int total=0;
        for(UUID org:orgs==null?List.<UUID>of():orgs){TenantContext.set(org,false);try{total+=processor.processForCurrentTenant();}
            catch(RuntimeException e){log.error("Envoi de notifications en échec pour l'association {} : {}",org,e.getMessage());}
            finally{TenantContext.clear();}}
        return total;
    }
}
