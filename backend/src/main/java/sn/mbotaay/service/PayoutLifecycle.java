package sn.mbotaay.service;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import sn.mbotaay.domain.Enums.PayoutStatus;
import sn.mbotaay.security.Permission;
import sn.mbotaay.service.Exceptions.BusinessRuleException;

/** Règles pures du cycle de vie d'une distribution et du contrôle « quatre yeux ». */
public final class PayoutLifecycle {

    public enum Action { SUBMIT, VALIDATE, PAY, CANCEL, REVERSE }

    private static final Map<PayoutStatus, Set<PayoutStatus>> NEXT = new EnumMap<>(PayoutStatus.class);

    static {
        NEXT.put(PayoutStatus.PLANNED, EnumSet.of(PayoutStatus.PENDING_VALIDATION, PayoutStatus.CANCELLED));
        NEXT.put(PayoutStatus.PENDING_VALIDATION, EnumSet.of(PayoutStatus.VALIDATED, PayoutStatus.CANCELLED));
        NEXT.put(PayoutStatus.VALIDATED, EnumSet.of(PayoutStatus.PAID, PayoutStatus.CANCELLED));
        NEXT.put(PayoutStatus.PAID, EnumSet.of(PayoutStatus.CANCELLED));   // uniquement par contrepassation
        NEXT.put(PayoutStatus.CANCELLED, EnumSet.noneOf(PayoutStatus.class));
    }

    private PayoutLifecycle() {}

    public static boolean canTransition(PayoutStatus from, PayoutStatus to) {
        return NEXT.get(from).contains(to);
    }

    public static void require(PayoutStatus from, PayoutStatus to, String message) {
        if (!canTransition(from, to)) {
            throw new BusinessRuleException(message);
        }
    }

    /** Quatre yeux : la personne qui a créé la distribution ne peut pas la valider. */
    public static void requireDifferentPerson(UUID creator, UUID validator) {
        if (creator.equals(validator)) {
            throw new BusinessRuleException(
                    "Contrôle à quatre yeux : la distribution doit être validée par une autre personne que celle qui l'a créée.");
        }
    }

    /** Actions proposées à CET utilisateur (statut + permissions + quatre yeux). Sert à piloter l'écran. */
    public static List<Action> actionsFor(PayoutStatus status, UUID creator, UUID actor, Set<Permission> permissions) {
        boolean manage = permissions.contains(Permission.PAYOUT_MANAGE);
        boolean validate = permissions.contains(Permission.PAYOUT_VALIDATE);
        List<Action> out = new ArrayList<>();
        switch (status) {
            case PLANNED -> {
                if (manage) { out.add(Action.SUBMIT); out.add(Action.CANCEL); }
            }
            case PENDING_VALIDATION -> {
                if (validate && !creator.equals(actor)) out.add(Action.VALIDATE);
                if (manage) out.add(Action.CANCEL);
            }
            case VALIDATED -> {
                if (manage) { out.add(Action.PAY); out.add(Action.CANCEL); }
            }
            case PAID -> {
                if (validate) out.add(Action.REVERSE);
            }
            case CANCELLED -> { }
        }
        return out;
    }
}
