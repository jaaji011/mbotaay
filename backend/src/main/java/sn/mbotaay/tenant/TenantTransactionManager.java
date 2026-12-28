package sn.mbotaay.tenant;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.util.UUID;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Au début de CHAQUE transaction, transmet le tenant à PostgreSQL via set_config(..., true).
 * Le paramètre est local à la transaction : il disparaît au COMMIT/ROLLBACK, donc aucune fuite
 * possible d'une requête à l'autre malgré le pool de connexions. Les politiques RLS s'appuient dessus.
 */
public class TenantTransactionManager extends JpaTransactionManager {

    public TenantTransactionManager(EntityManagerFactory emf) {
        super(emf);
    }

    @Override
    protected void doBegin(Object transaction, TransactionDefinition definition) {
        super.doBegin(transaction, definition);

        EntityManagerHolder holder = (EntityManagerHolder)
                TransactionSynchronizationManager.getResource(obtainEntityManagerFactory());
        if (holder == null) {
            throw new IllegalStateException("EntityManager introuvable : impossible de fixer le tenant");
        }
        EntityManager em = holder.getEntityManager();
        UUID tenant = TenantContext.tenantId();

        em.createNativeQuery("select set_config('app.current_tenant', :tenant, true), "
                        + "set_config('app.platform_admin', :platform, true)")
                .setParameter("tenant", tenant == null ? "" : tenant.toString())
                .setParameter("platform", String.valueOf(TenantContext.isPlatformAdmin()))
                .getSingleResult();
    }
}
