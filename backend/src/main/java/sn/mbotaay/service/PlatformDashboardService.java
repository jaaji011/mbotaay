package sn.mbotaay.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Indicateurs d'exploitation SaaS ; ne lit aucune donnée financière des associations. */
@Service
public class PlatformDashboardService {

    public record Summary(long organizations, long activeOrganizations, long suspendedOrganizations,
                          long trialSubscriptions, long activeSubscriptions, long expiredSubscriptions,
                          long expiringWithinSevenDays) {}

    public record OrganizationSubscription(UUID organizationId, String name, String slug, String organizationStatus,
                                           String country, Instant createdAt, String subscriptionStatus,
                                           String planCode, String planName, long priceXof, Integer maxMembers,
                                           Integer maxTontines, Instant subscriptionEndsAt) {}

    private final JdbcTemplate jdbc;

    public PlatformDashboardService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public Summary summary() {
        return jdbc.queryForObject("""
                select count(*) as organizations,
                       count(*) filter (where o.status = 'ACTIVE') as active_organizations,
                       count(*) filter (where o.status = 'SUSPENDED') as suspended_organizations,
                       count(*) filter (where sub.effective_status = 'TRIAL') as trial_subscriptions,
                       count(*) filter (where sub.effective_status = 'ACTIVE') as active_subscriptions,
                       count(*) filter (where sub.effective_status = 'EXPIRED') as expired_subscriptions,
                       count(*) filter (where sub.effective_status in ('TRIAL', 'ACTIVE')
                                         and sub.ends_at > now()
                                         and sub.ends_at <= now() + interval '7 days') as expiring_within_seven_days
                  from organization o
                  left join lateral (
                       select s.status as stored_status, s.starts_at, s.ends_at,
                              case when s.starts_at > now() then 'SCHEDULED'
                                   when s.status in ('TRIAL', 'ACTIVE') and s.ends_at <= now() then 'EXPIRED'
                                   else s.status end as effective_status
                         from subscription s
                        where s.organization_id = o.id
                        order by s.starts_at desc, s.created_at desc
                        limit 1
                  ) sub on true
                """, (rs, row) -> new Summary(rs.getLong("organizations"), rs.getLong("active_organizations"),
                rs.getLong("suspended_organizations"), rs.getLong("trial_subscriptions"),
                rs.getLong("active_subscriptions"), rs.getLong("expired_subscriptions"),
                rs.getLong("expiring_within_seven_days")));
    }

    @Transactional(readOnly = true)
    public List<OrganizationSubscription> recentOrganizations() {
        return jdbc.query("""
                select o.id, o.name, o.slug, o.status as organization_status, o.country, o.created_at,
                       sub.effective_status as subscription_status, sub.plan_code, sub.plan_name,
                       sub.price_xof, sub.max_members, sub.max_tontines, sub.ends_at
                  from organization o
                  left join lateral (
                       select s.status as stored_status, s.ends_at, p.code as plan_code, p.name as plan_name,
                              p.price_xof, p.max_members, p.max_tontines,
                              case when s.starts_at > now() then 'SCHEDULED'
                                   when s.status in ('TRIAL', 'ACTIVE') and s.ends_at <= now() then 'EXPIRED'
                                   else s.status end as effective_status
                         from subscription s
                         join subscription_plan p on p.id = s.plan_id
                        where s.organization_id = o.id
                        order by s.starts_at desc, s.created_at desc
                        limit 1
                  ) sub on true
                 order by o.created_at desc
                 limit 50
                """, (rs, row) -> new OrganizationSubscription(rs.getObject("id", UUID.class), rs.getString("name"),
                rs.getString("slug"), rs.getString("organization_status"), rs.getString("country"),
                rs.getTimestamp("created_at").toInstant(), rs.getString("subscription_status"),
                rs.getString("plan_code"), rs.getString("plan_name"), rs.getLong("price_xof"),
                rs.getObject("max_members", Integer.class), rs.getObject("max_tontines", Integer.class),
                rs.getTimestamp("ends_at") == null ? null : rs.getTimestamp("ends_at").toInstant()));
    }
}
