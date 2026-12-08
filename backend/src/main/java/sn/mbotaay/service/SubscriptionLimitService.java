package sn.mbotaay.service;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import sn.mbotaay.service.Exceptions.BusinessRuleException;

/** Applique les plafonds du forfait courant. Le verrou d'abonnement sérialise les créations d'un tenant. */
@Service
public class SubscriptionLimitService {

    private record Plan(String name, Integer maxMembers, Integer maxTontines) {}

    private final JdbcTemplate jdbc;

    public SubscriptionLimitService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void assertCanCreateMembers(UUID organizationId, int requested) {
        if (requested <= 0) return;
        Plan plan = lockCurrentPlan(organizationId);
        if (plan.maxMembers() == null) return;

        Integer current = jdbc.queryForObject(
                "select count(*) from member where status <> 'ARCHIVED'", Integer.class);
        int count = current == null ? 0 : current;
        if ((long) count + requested > plan.maxMembers()) {
            throw new BusinessRuleException("Le forfait « " + plan.name() + " » autorise au maximum "
                    + plan.maxMembers() + " membres non archivés. Il y en a " + count
                    + " et cette opération en ajouterait " + requested + ".");
        }
    }

    public void assertCanCreateTontine(UUID organizationId) {
        Plan plan = lockCurrentPlan(organizationId);
        if (plan.maxTontines() == null) return;

        Integer current = jdbc.queryForObject(
                "select count(*) from tontine where status <> 'CLOSED'", Integer.class);
        int count = current == null ? 0 : current;
        if (count >= plan.maxTontines()) {
            throw new BusinessRuleException("Le forfait « " + plan.name() + " » autorise au maximum "
                    + plan.maxTontines() + " tontines ouvertes. La limite est atteinte.");
        }
    }

    private Plan lockCurrentPlan(UUID organizationId) {
        List<Plan> plans = jdbc.query("""
                select p.name, p.max_members, p.max_tontines
                  from subscription s
                  join subscription_plan p on p.id = s.plan_id
                 where s.organization_id = ?
                   and s.status in ('TRIAL', 'ACTIVE')
                   and s.starts_at <= now() and s.ends_at > now()
                 order by s.starts_at desc, s.created_at desc
                 limit 1
                 for update of s
                 for share of p
                """, (rs, row) -> new Plan(rs.getString("name"), rs.getObject("max_members", Integer.class),
                        rs.getObject("max_tontines", Integer.class)), organizationId);
        if (plans.isEmpty()) {
            throw new BusinessRuleException("L’abonnement de cette association est expiré ou inactif. "
                    + "Contactez le propriétaire de la plateforme pour le renouveler.");
        }
        return plans.get(0);
    }
}
