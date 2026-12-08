package sn.mbotaay.security;

import static sn.mbotaay.security.Permission.*;

import java.util.EnumSet;
import java.util.Set;

/**
 * Rôles et permissions PAR DÉFAUT.
 * Séparation des tâches : la trésorière enregistre et rapproche, mais ne peut pas contrepasser ;
 * la contrepassation revient à la présidente ou à l'administrateur.
 * (Personnalisation par organisation : voir docs/ROADMAP.md.)
 */
public enum Role {
    PLATFORM_ADMIN(EnumSet.of(PLATFORM_MANAGE)),
    ORG_ADMIN(EnumSet.of(MEMBER_READ, MEMBER_WRITE, TONTINE_READ, TONTINE_WRITE, PAYMENT_RECORD, PAYMENT_CONFIRM,
            PAYMENT_REVERSE, PAYOUT_MANAGE, PAYOUT_VALIDATE, LEDGER_READ, DASHBOARD_READ, USER_MANAGE, ORG_SETTINGS,
            PENALTY_MANAGE, PENALTY_VALIDATE, EXPENSE_MANAGE, EXPENSE_VALIDATE, LOAN_MANAGE, LOAN_VALIDATE)),
    PRESIDENT(EnumSet.of(MEMBER_READ, TONTINE_READ, PAYMENT_CONFIRM, PAYMENT_REVERSE, PAYOUT_VALIDATE, LEDGER_READ, DASHBOARD_READ,
            PENALTY_MANAGE, PENALTY_VALIDATE, EXPENSE_MANAGE, EXPENSE_VALIDATE, LOAN_MANAGE, LOAN_VALIDATE)),
    TREASURER(EnumSet.of(MEMBER_READ, TONTINE_READ, PAYMENT_RECORD, PAYMENT_CONFIRM, PAYOUT_MANAGE, LEDGER_READ, DASHBOARD_READ, PENALTY_MANAGE, EXPENSE_MANAGE, LOAN_MANAGE)),
    SECRETARY(EnumSet.of(MEMBER_READ, MEMBER_WRITE, TONTINE_READ, DASHBOARD_READ)),
    COLLECTOR(EnumSet.of(MEMBER_READ, TONTINE_READ, PAYMENT_RECORD)),
    MEMBER(EnumSet.of(SELF_READ));

    private final Set<Permission> permissions;

    Role(Set<Permission> permissions) {
        this.permissions = permissions;
    }

    public Set<Permission> permissions() {
        return permissions;
    }

    public static boolean requiresTwoFactorEnrollment(Role role, boolean enabled) {
        return !enabled && (role == PLATFORM_ADMIN || role == ORG_ADMIN || role == TREASURER);
    }
}
