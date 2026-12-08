package sn.mbotaay.service;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Abonnement expiré : laisse consulter les données et accéder aux opérations de sécurité/facturation. */
@Component
public class SubscriptionAccessService {
    private final JdbcTemplate jdbc;

    public SubscriptionAccessService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public boolean hasActivePeriod(UUID organizationId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select auth_subscription_active(?)", Boolean.class, organizationId));
    }
}
