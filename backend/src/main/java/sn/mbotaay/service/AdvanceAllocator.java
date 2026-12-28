package sn.mbotaay.service;

import java.util.ArrayList;
import java.util.List;

/**
 * Répartition d'un paiement sur des échéances ordonnées (la première est celle visée, puis les suivantes par cycle) :
 * on solde chaque échéance dans l'ordre, et le trop-perçu passe à la suivante. Classe pure, sans dépendance.
 */
public final class AdvanceAllocator {

    /** index : position dans la liste fournie ; amountXof : part du paiement affectée à cette échéance. */
    public record Slice(int index, long amountXof) {}

    private AdvanceAllocator() {}

    /** Total que l'on peut encore encaisser sur ces échéances. */
    public static long capacity(long[] remainings) {
        long total = 0;
        for (long r : remainings) {
            total += Math.max(0, r);
        }
        return total;
    }

    /** @throws IllegalArgumentException si le montant est nul/négatif ou dépasse la capacité */
    public static List<Slice> allocate(long amountXof, long[] remainings) {
        if (amountXof <= 0) {
            throw new IllegalArgumentException("Le montant doit être positif");
        }
        if (amountXof > capacity(remainings)) {
            throw new IllegalArgumentException("Le montant dépasse ce qu'il reste à payer");
        }
        List<Slice> slices = new ArrayList<>();
        long left = amountXof;
        for (int i = 0; i < remainings.length && left > 0; i++) {
            long part = Math.min(left, Math.max(0, remainings[i]));
            if (part > 0) {
                slices.add(new Slice(i, part));
                left -= part;
            }
        }
        return slices;
    }
}
