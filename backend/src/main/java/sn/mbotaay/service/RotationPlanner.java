package sn.mbotaay.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import sn.mbotaay.service.Exceptions.BusinessRuleException;

/** Règles pures de l'ordre de passage (sans accès base, testables seules). */
public final class RotationPlanner {

    private RotationPlanner() {}

    /** Bénéficiaire du cycle n : le n-ième de la liste ordonnée, en recommençant au premier après le dernier. */
    public static <T> T beneficiaryForCycle(List<T> ordered, int cycleNo) {
        if (ordered.isEmpty()) {
            throw new BusinessRuleException("Aucun participant : impossible de désigner un bénéficiaire.");
        }
        if (cycleNo < 1) {
            throw new IllegalArgumentException("Le cycle commence à 1");
        }
        return ordered.get((cycleNo - 1) % ordered.size());
    }

    /** Tirage au sort équitable (Fisher-Yates via Collections.shuffle). Le générateur est fourni par l'appelant. */
    public static <T> List<T> draw(Collection<T> members, Random random) {
        List<T> copy = new ArrayList<>(members);
        Collections.shuffle(copy, random);
        return copy;
    }

    /** L'ordre fourni doit contenir chaque participant actif exactement une fois, et personne d'autre. */
    public static <T> void requireExactSet(List<T> given, Collection<T> expected) {
        Set<T> seen = new HashSet<>();
        for (T t : given) {
            if (!seen.add(t)) {
                throw new BusinessRuleException("Un participant apparaît plusieurs fois dans l'ordre de passage.");
            }
        }
        if (!seen.equals(new HashSet<>(expected))) {
            throw new BusinessRuleException("L'ordre de passage doit contenir exactement tous les participants actifs.");
        }
    }
}
