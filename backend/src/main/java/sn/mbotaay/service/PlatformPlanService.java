package sn.mbotaay.service;

import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.service.Exceptions.BusinessRuleException;
import sn.mbotaay.service.Exceptions.NotFoundException;

/** Catalogue des forfaits utilisé par les factures et les renouvellements d'abonnement. */
@Service
public class PlatformPlanService {

    private static final Logger log = LoggerFactory.getLogger(PlatformPlanService.class);

    public record Plan(UUID id, String code, String name, String billingPeriod, long priceXof,
                       Integer maxMembers, Integer maxTontines, boolean active) {}

    public record Update(String name, long priceXof, Integer maxMembers, Integer maxTontines, boolean active) {}

    private final JdbcTemplate jdbc;

    public PlatformPlanService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<Plan> list() {
        return jdbc.query("""
                select id, code, name, billing_period, price_xof, max_members, max_tontines, active
                  from subscription_plan
                 order by price_xof, code
                """, (rs, row) -> new Plan(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getString("billing_period"), rs.getLong("price_xof"), rs.getObject("max_members", Integer.class),
                rs.getObject("max_tontines", Integer.class), rs.getBoolean("active")));
    }

    @Transactional
    public Plan update(UUID id, Update update, UUID actorId) {
        List<Plan> found = jdbc.query("""
                select id, code, name, billing_period, price_xof, max_members, max_tontines, active
                  from subscription_plan where id = ? for update
                """, (rs, row) -> new Plan(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getString("billing_period"), rs.getLong("price_xof"), rs.getObject("max_members", Integer.class),
                rs.getObject("max_tontines", Integer.class), rs.getBoolean("active")), id);
        if (found.isEmpty()) throw new NotFoundException("Forfait introuvable.");
        Plan before = found.get(0);
        if ("TRIAL".equals(before.code()) && !update.active()) {
            throw new BusinessRuleException("Le forfait d’essai ne peut pas être désactivé tant que l’inscription publique l’utilise.");
        }
        jdbc.update("""
                update subscription_plan
                   set name = ?, price_xof = ?, max_members = ?, max_tontines = ?, active = ?
                 where id = ?
                """, update.name().trim(), update.priceXof(), update.maxMembers(), update.maxTontines(), update.active(), id);
        log.warn("AUDIT PLATEFORME : forfait {} modifié par {} (prix {}→{}, membres {}→{}, tontines {}→{}, actif {}→{})",
                before.code(), actorId, before.priceXof(), update.priceXof(), before.maxMembers(), update.maxMembers(),
                before.maxTontines(), update.maxTontines(), before.active(), update.active());
        return new Plan(before.id(), before.code(), update.name().trim(), before.billingPeriod(), update.priceXof(),
                update.maxMembers(), update.maxTontines(), update.active());
    }
}
