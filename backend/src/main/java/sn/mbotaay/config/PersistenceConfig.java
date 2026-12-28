package sn.mbotaay.config;

import jakarta.persistence.EntityManagerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import sn.mbotaay.tenant.TenantTransactionManager;

@Configuration
public class PersistenceConfig {

    /** Remplace le gestionnaire de transactions par défaut pour injecter le tenant dans PostgreSQL. */
    @Bean(name = "transactionManager")
    PlatformTransactionManager transactionManager(EntityManagerFactory emf) {
        return new TenantTransactionManager(emf);
    }
}
