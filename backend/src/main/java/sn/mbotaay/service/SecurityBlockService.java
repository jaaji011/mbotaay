package sn.mbotaay.service;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.Exceptions.BusinessRuleException;

/**
 * Blocages en cours (trop de tentatives) qui concernent les comptes de L'association de l'administrateur, et leur levée.
 * L'association vient toujours du jeton ; les fonctions SQL refusent tout compte d'une autre association.
 */
@Service
public class SecurityBlockService {

    public record Block(String kind, String key, String fullName, String email, String ip, int attempts, Instant lastAt, int retryAfterSeconds) {}

    private final JdbcTemplate jdbc;
    private final AuditService audit;

    public SecurityBlockService(JdbcTemplate jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<Block> list(AuthPrincipal actor) {
        if (actor.organizationId() == null) {
            return List.of();
        }
        return jdbc.query("select bucket, key, full_name, email, ip, attempts, last_at, retry_after from rate_blocked_for_org(?)",
                (rs, i) -> new Block("twofactor".equals(rs.getString("bucket")) ? "TWO_FACTOR" : "LOGIN", rs.getString("key"),
                        rs.getString("full_name"), rs.getString("email"), rs.getString("ip"), rs.getInt("attempts"),
                        rs.getTimestamp("last_at").toInstant(), rs.getInt("retry_after")),
                actor.organizationId());
    }

    @Transactional
    public void unblock(AuthPrincipal actor, String kind, String key) {
        String bucket = switch (kind) {
            case "LOGIN" -> AuthThrottle.LOGIN_ACCOUNT;
            case "TWO_FACTOR" -> AuthThrottle.TWO_FACTOR;
            default -> throw new BusinessRuleException("Type de blocage inconnu.");
        };
        Integer removed = actor.organizationId() == null ? 0
                : jdbc.queryForObject("select rate_unblock_for_org(?, ?, ?)", Integer.class, actor.organizationId(), bucket, key);
        if (removed == null || removed == 0) {
            throw new Exceptions.NotFoundException("Ce blocage n'existe plus.");
        }
        var details = new HashMap<String, Object>();
        details.put("kind", kind);
        audit.log(actor, "SECURITY_BLOCK_LIFTED", "rate_event", null, details);
    }
}
