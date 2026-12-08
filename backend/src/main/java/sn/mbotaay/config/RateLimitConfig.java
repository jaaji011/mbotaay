package sn.mbotaay.config;

import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import sn.mbotaay.service.JdbcRateStore;
import sn.mbotaay.service.MemoryRateStore;
import sn.mbotaay.service.RateStore;

@Configuration
public class RateLimitConfig {

    /** database (défaut) : compteurs partagés par toutes les instances ; memory : une seule instance. */
    @Bean
    RateStore rateStore(DataSource ds, @Value("${app.rate-limit.store:database}") String store) {
        return "memory".equalsIgnoreCase(store) ? new MemoryRateStore() : new JdbcRateStore(ds);
    }
}
