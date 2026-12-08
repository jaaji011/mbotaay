package sn.mbotaay.security;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Applique les dérogations de permissions par association au rôle par défaut. */
@Component
public class PermissionResolver {
    private static final Set<Permission> CUSTOMIZABLE = EnumSet.of(
            Permission.MEMBER_READ, Permission.MEMBER_WRITE, Permission.TONTINE_READ, Permission.TONTINE_WRITE,
            Permission.PAYMENT_RECORD, Permission.PAYMENT_CONFIRM, Permission.PAYMENT_REVERSE,
            Permission.PAYOUT_MANAGE, Permission.PAYOUT_VALIDATE, Permission.LEDGER_READ, Permission.DASHBOARD_READ,
            Permission.PENALTY_MANAGE, Permission.PENALTY_VALIDATE, Permission.EXPENSE_MANAGE,
            Permission.EXPENSE_VALIDATE, Permission.LOAN_MANAGE, Permission.LOAN_VALIDATE);
    private final JdbcTemplate jdbc;

    public PermissionResolver(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public Set<Permission> resolve(UUID userId, UUID organizationId, Role role) {
        EnumSet<Permission> result = role.permissions().isEmpty()
                ? EnumSet.noneOf(Permission.class) : EnumSet.copyOf(role.permissions());
        if (organizationId == null || role == Role.ORG_ADMIN || role == Role.PLATFORM_ADMIN || role == Role.MEMBER) return result;
        List<Override> rows = jdbc.query("select permission, enabled from auth_role_permissions(?, ?, ?)",
                (rs, row) -> new Override(Permission.valueOf(rs.getString("permission")), rs.getBoolean("enabled")),
                userId, organizationId, role.name());
        for (Override row : rows) {
            if (!CUSTOMIZABLE.contains(row.permission())) continue;
            if (row.enabled()) result.add(row.permission()); else result.remove(row.permission());
        }
        return result;
    }

    public static Set<Permission> customizable() { return CUSTOMIZABLE; }
    private record Override(Permission permission, boolean enabled) {}
}
