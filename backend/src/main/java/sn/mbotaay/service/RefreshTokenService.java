package sn.mbotaay.service;

import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import sn.mbotaay.security.JwtService;
import sn.mbotaay.security.Role;
import sn.mbotaay.web.Dtos.AuthResponse;

/** Jetons de renouvellement opaques, rotatifs et dont seule l'empreinte est conservée en base. */
@Service
public class RefreshTokenService {

    private record Account(UUID userId, UUID organizationId, Role role, String fullName,
                          int tokenVersion, boolean mustChangePassword) {}

    private final JdbcTemplate jdbc;
    private final JwtService jwt;
    private final sn.mbotaay.security.SessionValidator sessions;
    private final int ttlDays;

    public RefreshTokenService(JdbcTemplate jdbc, JwtService jwt, sn.mbotaay.security.SessionValidator sessions,
                               @Value("${app.jwt.refresh-ttl-days:30}") int ttlDays) {
        if (ttlDays < 1 || ttlDays > 90) throw new IllegalArgumentException("JWT_REFRESH_TTL_DAYS doit être entre 1 et 90.");
        this.jdbc = jdbc;
        this.jwt = jwt;
        this.sessions = sessions;
        this.ttlDays = ttlDays;
    }

    /** Les mots de passe provisoires ne reçoivent pas de jeton durable. */
    public String issue(UUID userId, int tokenVersion, boolean mustChangePassword) {
        if (mustChangePassword) return null;
        String token = TokenCodec.newToken();
        Boolean issued = jdbc.queryForObject("select auth_issue_refresh(?, ?, ?, ?)", Boolean.class,
                userId, tokenVersion, TokenCodec.hash(token), ttlDays);
        return Boolean.TRUE.equals(issued) ? token : null;
    }

    /** Consomme le jeton courant et le remplace dans la même fonction SQL atomique. */
    public AuthResponse rotate(String oldToken) {
        if (oldToken == null || oldToken.length() != 43) throw invalid();
        String nextToken = TokenCodec.newToken();
        List<Account> accounts = jdbc.query("select * from auth_rotate_refresh(?, ?, ?)",
                (rs, row) -> new Account(rs.getObject("session_user_id", UUID.class),
                        rs.getObject("organization_id", UUID.class), Role.valueOf(rs.getString("role")),
                        rs.getString("full_name"), rs.getInt("token_version"), rs.getBoolean("must_change_password")),
                TokenCodec.hash(oldToken), TokenCodec.hash(nextToken), ttlDays);
        if (accounts.isEmpty()) throw invalid();
        Account account = accounts.get(0);
        String access = jwt.issue(account.userId(), account.organizationId(), account.role(),
                account.mustChangePassword(), account.tokenVersion());
        boolean twoFactorEnabled = sessions.validate(account.userId(), account.tokenVersion()).twoFactorEnabled();
        return new AuthResponse(access, jwt.ttlSeconds(), account.userId(), account.fullName(), account.role(),
                account.organizationId(), account.mustChangePassword(), null, null, nextToken,
                Role.requiresTwoFactorEnrollment(account.role(), twoFactorEnabled));
    }

    /** Révoque seulement la famille de renouvellement présentée (déconnexion de cet appareil). */
    public void revoke(String token) {
        if (token == null || token.length() != 43) return;
        jdbc.query("select auth_revoke_refresh(?)", (org.springframework.jdbc.core.RowCallbackHandler) rs -> {},
                TokenCodec.hash(token));
    }

    private static BadCredentialsException invalid() {
        return new BadCredentialsException("Jeton de renouvellement invalide ou expiré.");
    }
}
