package sn.mbotaay.service;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import sn.mbotaay.domain.Enums.TontineStatus;

/**
 * Cycle de vie d'une tontine (règles pures, sans accès base : faciles à tester).
 *
 * <pre>
 *   BROUILLON ──► ACTIVE ◄──► SUSPENDED
 *                   │            │
 *                   └──► CLOTUREE ◄┘      (CLOTUREE est définitive : lecture seule)
 * </pre>
 *
 * Un brouillon sans aucune donnée financière peut être supprimé ; toute autre tontine se clôture
 * (son historique reste consultable, rien n'est jamais effacé).
 */
public final class TontineLifecycle {

    private static final Map<TontineStatus, Set<TontineStatus>> NEXT = new EnumMap<>(TontineStatus.class);

    static {
        NEXT.put(TontineStatus.DRAFT, EnumSet.of(TontineStatus.ACTIVE));
        NEXT.put(TontineStatus.ACTIVE, EnumSet.of(TontineStatus.SUSPENDED, TontineStatus.CLOSED));
        NEXT.put(TontineStatus.SUSPENDED, EnumSet.of(TontineStatus.ACTIVE, TontineStatus.CLOSED));
        NEXT.put(TontineStatus.CLOSED, EnumSet.noneOf(TontineStatus.class));
    }

    private TontineLifecycle() {}

    /** Statuts accessibles depuis {@code from}, dans l'ordre de l'énumération. */
    public static List<TontineStatus> next(TontineStatus from) {
        return Arrays.stream(TontineStatus.values()).filter(NEXT.get(from)::contains).toList();
    }

    public static boolean canTransition(TontineStatus from, TontineStatus to) {
        return NEXT.get(from).contains(to);
    }

    /** Suspendre ou clôturer exige un motif (journalisé). */
    public static boolean needsReason(TontineStatus target) {
        return target == TontineStatus.SUSPENDED || target == TontineStatus.CLOSED;
    }

    /** Une tontine clôturée est en lecture seule. */
    public static boolean isEditable(TontineStatus status) {
        return status != TontineStatus.CLOSED;
    }

    /** Seul un brouillon peut être supprimé (et encore, s'il n'a aucune donnée financière : vérifié par le service). */
    public static boolean isDeletable(TontineStatus status) {
        return status == TontineStatus.DRAFT;
    }
}
