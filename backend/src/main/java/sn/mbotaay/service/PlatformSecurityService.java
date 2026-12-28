package sn.mbotaay.service;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.Exceptions.BusinessRuleException;
import sn.mbotaay.service.Exceptions.NotFoundException;

/**
 * Tous les blocages en cours, y compris ceux qui visent une adresse IP seule (sans compte) : réservé au propriétaire
 * de la plateforme (PLATFORM_MANAGE, vérifié par le contrôleur).
 * Les levées sont tracées dans les journaux applicatifs (le journal d'audit est propre à une association).
 */
@Service
public class PlatformSecurityService {

    private static final Logger log = LoggerFactory.getLogger(PlatformSecurityService.class);
    private static final Set<String> BUCKETS = Set.of(AuthThrottle.LOGIN_IP, AuthThrottle.LOGIN_ACCOUNT, AuthThrottle.FORGOT,
            AuthThrottle.RESET, AuthThrottle.REGISTER, AuthThrottle.TWO_FACTOR, AuthThrottle.TWO_FACTOR_IP, "account_lock");

    public record Block(String bucket, String key, String organizationName, String fullName, String email, String ip,
                        int attempts, Instant lastAt, int retryAfterSeconds) {}

    private final JdbcTemplate jdbc;

    public PlatformSecurityService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Block> list() {
        return jdbc.query("select bucket, key, org_name, full_name, email, ip, attempts, last_at, retry_after from rate_blocked_all()",
                (rs, i) -> new Block(rs.getString("bucket"), rs.getString("key"), rs.getString("org_name"), rs.getString("full_name"),
                        rs.getString("email"), rs.getString("ip"), rs.getInt("attempts"), rs.getTimestamp("last_at").toInstant(),
                        rs.getInt("retry_after")));
    }

    public void unblock(AuthPrincipal actor, String bucket, String key) {
        if (!BUCKETS.contains(bucket)) {
            throw new BusinessRuleException("Type de blocage inconnu.");
        }
        Integer removed;
        if ("account_lock".equals(bucket)) {
            UUID userId;
            try { userId = UUID.fromString(key); }
            catch (IllegalArgumentException e) { throw new NotFoundException("Ce blocage n'existe plus."); }
            removed = jdbc.queryForObject("select security_unlock_account(?, ?)", Integer.class, userId, actor.userId());
        } else {
            removed = jdbc.queryForObject("select rate_unblock_any(?, ?)", Integer.class, bucket, key);
        }
        if (removed == null || removed == 0) {
            throw new NotFoundException("Ce blocage n'existe plus.");
        }
        log.warn("AUDIT PLATEFORME : blocage levé par {} (type {}, clé {})", actor.userId(), bucket, key);
    }
}
