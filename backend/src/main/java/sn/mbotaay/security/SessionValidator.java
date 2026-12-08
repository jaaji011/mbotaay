package sn.mbotaay.security;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Vérifie à chaque requête que le compte du jeton est toujours valable : même version de jeton, compte actif,
 * association active. C'est ce qui rend la désactivation, la réinitialisation et « déconnecter partout » IMMÉDIATES.
 * Coût : une lecture par clé primaire via une fonction SQL étroite (hors RLS, ne renvoie que des attributs de session).
 */
@Component
public class SessionValidator {

    public record Validation(boolean valid, boolean twoFactorEnabled) {}

    private final JdbcTemplate jdbc;

    public SessionValidator(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean isValid(UUID userId, int tokenVersion) {
        return validate(userId, tokenVersion).valid();
    }

    public Validation validate(UUID userId, int tokenVersion) {
        List<Validation> rows = jdbc.query(
                "select token_version, status, org_status, totp_enabled from auth_session(?)",
                (rs, i) -> new Validation(rs.getInt("token_version") == tokenVersion
                        && "ACTIVE".equals(rs.getString("status"))
                        && (rs.getString("org_status") == null || "ACTIVE".equals(rs.getString("org_status"))),
                        rs.getBoolean("totp_enabled")),
                userId);
        return rows.isEmpty() ? new Validation(false, false) : rows.get(0);
    }
}
