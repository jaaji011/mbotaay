package sn.mbotaay.service;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.AppUser;
import sn.mbotaay.domain.Enums.Direction;
import sn.mbotaay.domain.Enums.EntryType;
import sn.mbotaay.domain.Enums.InstallmentStatus;
import sn.mbotaay.domain.Enums.LedgerAccount;
import sn.mbotaay.domain.Enums.MemberStatus;
import sn.mbotaay.domain.Enums.ParticipantStatus;
import sn.mbotaay.domain.Enums.PaymentStatus;
import sn.mbotaay.domain.Enums.PayoutStatus;
import sn.mbotaay.domain.Enums.RotationMode;
import sn.mbotaay.domain.Enums.TontineStatus;
import sn.mbotaay.domain.Installment;
import sn.mbotaay.domain.LedgerEntry;
import sn.mbotaay.domain.Member;
import sn.mbotaay.domain.Payout;
import sn.mbotaay.domain.Tontine;
import sn.mbotaay.domain.TontineParticipant;
import sn.mbotaay.repo.InstallmentRepository;
import sn.mbotaay.repo.LedgerRepository;
import sn.mbotaay.repo.MemberRepository;
import sn.mbotaay.repo.ParticipantRepository;
import sn.mbotaay.repo.PaymentRepository;
import sn.mbotaay.repo.PayoutRepository;
import sn.mbotaay.repo.TontineRepository;
import sn.mbotaay.repo.UserRepository;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.Exceptions.BusinessRuleException;
import sn.mbotaay.service.Exceptions.NotFoundException;

/**
 * Ordre de passage et distributions du pot aux bénéficiaires.
 * Chaque méthode publique est UNE transaction atomique (distribution + grand livre + audit).
 */
@Service
public class PayoutService {

    private static final Set<InstallmentStatus> LIVE = EnumSet.of(InstallmentStatus.PENDING, InstallmentStatus.PARTIAL, InstallmentStatus.PAID);
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Un participant avec les informations du membre. */
    public record ParticipantView(TontineParticipant participant, Member member) {}

    /** Ordre de passage d'une tontine. locked = une distribution non annulée existe : l'ordre ne bouge plus. */
    public record RotationView(RotationMode mode, boolean locked, List<ParticipantView> participants) {}

    /** Une distribution avec les noms utiles à l'affichage. */
    public record PayoutView(Payout payout, String beneficiaryName, String createdByName, String validatedByName) {}

    private final TontineRepository tontines;
    private final MemberRepository members;
    private final ParticipantRepository participants;
    private final InstallmentRepository installments;
    private final PaymentRepository payments;
    private final PayoutRepository payouts;
    private final LedgerRepository ledger;
    private final UserRepository users;
    private final AuditService audit;

    public PayoutService(TontineRepository tontines, MemberRepository members, ParticipantRepository participants,
                         InstallmentRepository installments, PaymentRepository payments, PayoutRepository payouts,
                         LedgerRepository ledger, UserRepository users, AuditService audit) {
        this.tontines = tontines;
        this.members = members;
        this.participants = participants;
        this.installments = installments;
        this.payments = payments;
        this.payouts = payouts;
        this.ledger = ledger;
        this.users = users;
        this.audit = audit;
    }

    // ------------------------------------------------------------ ordre de passage

    @Transactional(readOnly = true)
    public RotationView rotation(UUID tontineId) {
        Tontine t = tontine(tontineId);
        return new RotationView(t.getRotationMode(), rotationLocked(tontineId), participantViews(tontineId, false));
    }

    /** Ordre MANUEL : l'administrateur fournit la liste complète des membres dans l'ordre voulu. */
    @Transactional
    public RotationView setRotation(UUID tontineId, List<UUID> memberIds, AuthPrincipal actor) {
        Tontine t = tontine(tontineId);
        requireRotationEditable(t);
        if (t.getRotationMode() != RotationMode.MANUAL) {
            throw new BusinessRuleException("Cette tontine est en ordre automatique : utilisez le tirage au sort, "
                    + "ou passez-la en ordre manuel.");
        }
        applyOrder(tontineId, memberIds);
        Map<String, Object> d = new HashMap<>();
        d.put("mode", "MANUAL");
        d.put("order", memberIds.stream().map(UUID::toString).toList());
        audit.log(actor, "ROTATION_SET", "tontine", tontineId, d);
        return rotation(tontineId);
    }

    /** Ordre AUTOMATIQUE : tirage au sort équitable, tracé dans l'audit. */
    @Transactional
    public RotationView drawRotation(UUID tontineId, AuthPrincipal actor) {
        Tontine t = tontine(tontineId);
        requireRotationEditable(t);
        if (t.getRotationMode() != RotationMode.AUTO) {
            throw new BusinessRuleException("Cette tontine est en ordre manuel : définissez l'ordre à la main, "
                    + "ou passez-la en ordre automatique.");
        }
        List<UUID> active = participants.findByTontineIdAndStatus(tontineId, ParticipantStatus.ACTIVE).stream()
                .map(TontineParticipant::getMemberId).toList();
        if (active.isEmpty()) {
            throw new BusinessRuleException("Ajoutez des participants avant de tirer l'ordre de passage.");
        }
        List<UUID> order = RotationPlanner.draw(active, RANDOM);
        applyOrder(tontineId, order);
        Map<String, Object> d = new HashMap<>();
        d.put("mode", "AUTO");
        d.put("order", order.stream().map(UUID::toString).toList());
        audit.log(actor, "ROTATION_DRAWN", "tontine", tontineId, d);
        return rotation(tontineId);
    }

    private void requireRotationEditable(Tontine t) {
        if (t.getStatus() == TontineStatus.CLOSED) {
            throw new BusinessRuleException("Cette tontine est clôturée.");
        }
        if (rotationLocked(t.getId())) {
            throw new BusinessRuleException(
                    "L'ordre de passage ne peut plus changer : des distributions ont déjà été planifiées. Annulez-les d'abord.");
        }
    }

    private boolean rotationLocked(UUID tontineId) {
        return payouts.existsByTontineIdAndStatusNot(tontineId, PayoutStatus.CANCELLED);
    }

    private void applyOrder(UUID tontineId, List<UUID> orderedMemberIds) {
        List<TontineParticipant> all = participants.findByTontineId(tontineId);
        Map<UUID, TontineParticipant> active = new HashMap<>();
        for (TontineParticipant p : all) {
            if (p.getStatus() == ParticipantStatus.ACTIVE) {
                active.put(p.getMemberId(), p);
            }
        }
        RotationPlanner.requireExactSet(orderedMemberIds, active.keySet());
        // La contrainte d'unicité (tontine, rang) interdit les doublons même passagers : on libère d'abord tous les rangs.
        for (TontineParticipant p : all) {
            p.setRotationOrder(null);
        }
        participants.saveAllAndFlush(all);
        int rank = 1;
        for (UUID memberId : orderedMemberIds) {
            active.get(memberId).setRotationOrder(rank++);
        }
        participants.saveAllAndFlush(new ArrayList<>(active.values()));
    }

    // ------------------------------------------------------------ distributions

    @Transactional(readOnly = true)
    public List<PayoutView> list(UUID tontineId) {
        tontine(tontineId);
        return views(payouts.findByTontineIdOrderByCycleNoAscCreatedAtAsc(tontineId));
    }

    /**
     * Planifie une distribution pour chaque cycle généré qui n'en a pas encore.
     * Le bénéficiaire du cycle n est le n-ième de l'ordre de passage (on recommence au premier après le dernier).
     */
    @Transactional
    public List<PayoutView> plan(UUID tontineId, AuthPrincipal actor) {
        Tontine t = tontineForUpdate(tontineId);
        if (t.getStatus() != TontineStatus.ACTIVE) {
            throw new BusinessRuleException("Seule une tontine active peut planifier des distributions.");
        }
        List<TontineParticipant> active = participants.findByTontineIdAndStatus(tontineId, ParticipantStatus.ACTIVE);
        if (active.isEmpty() || active.stream().anyMatch(p -> p.getRotationOrder() == null)) {
            throw new BusinessRuleException("Définissez d'abord l'ordre de passage de tous les participants.");
        }
        List<UUID> ordered = active.stream()
                .sorted(Comparator.comparing(TontineParticipant::getRotationOrder))
                .map(TontineParticipant::getMemberId).toList();

        Set<Integer> already = new HashSet<>(payouts.activeCycles(tontineId, PayoutStatus.CANCELLED));
        Map<Integer, List<Installment>> byCycle = installments.findByTontineIdOrderByCycleNoAscDueDateAsc(tontineId).stream()
                .filter(i -> LIVE.contains(i.getStatus()))
                .collect(Collectors.groupingBy(Installment::getCycleNo));
        if (byCycle.isEmpty()) {
            throw new BusinessRuleException("Générez d'abord les échéances : il n'y a aucun cycle à distribuer.");
        }

        List<Payout> created = new ArrayList<>();
        for (int cycle : byCycle.keySet().stream().sorted().toList()) {
            if (already.contains(cycle)) {
                continue;
            }
            Payout p = new Payout();
            p.setTontineId(tontineId);
            p.setCycleNo(cycle);
            p.setBeneficiaryMemberId(RotationPlanner.beneficiaryForCycle(ordered, cycle));
            p.setExpectedXof(byCycle.get(cycle).stream().mapToLong(Installment::getAmountDueXof).sum());
            p.setCreatedBy(actor.userId());
            created.add(p);
        }
        if (created.isEmpty()) {
            throw new BusinessRuleException("Tous les cycles générés ont déjà une distribution.");
        }
        payouts.saveAllAndFlush(created);
        for (Payout p : created) {
            audit.log(actor, "PAYOUT_PLANNED", "payout", p.getId(), details(p, null));
        }
        return views(created);
    }

    /** PLANNED → PENDING_VALIDATION : le pot du cycle doit être entièrement collecté. */
    @Transactional
    public PayoutView submit(UUID payoutId, AuthPrincipal actor) {
        Payout p = lock(payoutId);
        PayoutLifecycle.require(p.getStatus(), PayoutStatus.PENDING_VALIDATION,
                "Seule une distribution planifiée peut être soumise à validation.");
        requireActive(tontine(p.getTontineId()));
        requireActiveBeneficiary(p);
        p.setExpectedXof(collected(p));
        if (p.getExpectedXof() <= 0) {
            throw new BusinessRuleException("Rien n'a été collecté pour ce cycle.");
        }
        p.setStatus(PayoutStatus.PENDING_VALIDATION);
        audit.log(actor, "PAYOUT_SUBMITTED", "payout", p.getId(), details(p, null));
        return view(p);
    }

    /** PENDING_VALIDATION → VALIDATED : par une AUTRE personne que le créateur (quatre yeux). */
    @Transactional
    public PayoutView validate(UUID payoutId, AuthPrincipal actor) {
        Payout p = lock(payoutId);
        PayoutLifecycle.require(p.getStatus(), PayoutStatus.VALIDATED,
                "Seule une distribution en attente de validation peut être validée.");
        PayoutLifecycle.requireDifferentPerson(p.getCreatedBy(), actor.userId());
        p.setValidatedBy(actor.userId());
        p.setStatus(PayoutStatus.VALIDATED);
        audit.log(actor, "PAYOUT_VALIDATED", "payout", p.getId(), details(p, null));
        return view(p);
    }

    /** VALIDATED → PAID : versement au bénéficiaire, écriture de sortie au grand livre. */
    @Transactional
    public PayoutView pay(UUID payoutId, AuthPrincipal actor) {
        return pay(payoutId,LedgerAccount.CASH,actor);
    }

    @Transactional
    public PayoutView pay(UUID payoutId, LedgerAccount accountType, AuthPrincipal actor) {
        Tontine t = tontineForUpdate(lockedTontineId(payoutId));   // verrou tontine d'abord : solde sans course
        Payout p = lock(payoutId);
        PayoutLifecycle.require(p.getStatus(), PayoutStatus.PAID,
                "Seule une distribution validée peut être versée.");
        requireActive(t);
        requireActiveBeneficiary(p);
        long amount = collected(p);
        if (amount != p.getExpectedXof()) {
            throw new BusinessRuleException("Le montant collecté a changé depuis la soumission (contrepassation ?) : "
                    + "annulez cette distribution et planifiez-la de nouveau.");
        }
        long balance = ledger.sumByTontineAndAccount(t.getId(),accountType,Direction.IN) - ledger.sumByTontineAndAccount(t.getId(),accountType,Direction.OUT);
        if (balance < amount) {
            throw new BusinessRuleException("Solde de la tontine insuffisant pour ce versement (" + balance + " FCFA en caisse).");
        }
        ledger.save(LedgerEntry.forPayout(t.getId(), EntryType.PAYOUT, Direction.OUT, amount, p.getId(),
                p.getBeneficiaryMemberId(), null, accountType, reference(p), "Distribution cycle " + p.getCycleNo(), actor.userId()));
        p.setDistributedXof(amount);
        p.setDistributedAt(Instant.now());
        p.setStatus(PayoutStatus.PAID);
        audit.log(actor, "PAYOUT_PAID", "payout", p.getId(), details(p, null));
        return view(p);
    }

    /** Annule une distribution pas encore versée. Le motif est obligatoire et tracé. */
    @Transactional
    public PayoutView cancel(UUID payoutId, String reason, AuthPrincipal actor) {
        requireReason(reason, "annuler une distribution");
        Payout p = lock(payoutId);
        if (p.getStatus() == PayoutStatus.PAID) {
            throw new BusinessRuleException("Une distribution versée ne s'annule pas : contrepassez-la.");
        }
        PayoutLifecycle.require(p.getStatus(), PayoutStatus.CANCELLED, "Cette distribution est déjà annulée.");
        p.setStatus(PayoutStatus.CANCELLED);
        audit.log(actor, "PAYOUT_CANCELLED", "payout", p.getId(), details(p, reason.trim()));
        return view(p);
    }

    /** Contrepasse une distribution versée : écriture inverse AJOUTÉE au grand livre, l'originale n'est jamais touchée. */
    @Transactional
    public PayoutView reverse(UUID payoutId, String reason, AuthPrincipal actor) {
        requireReason(reason, "contrepasser une distribution");
        tontineForUpdate(lockedTontineId(payoutId));
        Payout p = lock(payoutId);
        if (p.getStatus() != PayoutStatus.PAID) {
            throw new BusinessRuleException("Seule une distribution versée peut être contrepassée.");
        }
        LedgerEntry original = ledger.findFirstByPayoutIdAndEntryType(p.getId(), EntryType.PAYOUT)
                .orElseThrow(() -> new IllegalStateException("Écriture comptable introuvable pour la distribution " + p.getId()));
        ledger.save(LedgerEntry.forPayout(p.getTontineId(), EntryType.REVERSAL, Direction.IN, original.getAmountXof(),
                p.getId(), p.getBeneficiaryMemberId(), original.getId(), original.getAccountType(), original.getReference() + "-REV",
                "Contrepassation : " + reason.trim(), actor.userId()));
        p.setStatus(PayoutStatus.CANCELLED);
        Map<String, Object> d = details(p, reason.trim());
        d.put("reversedEntryId", original.getId().toString());
        audit.log(actor, "PAYOUT_REVERSED", "payout", p.getId(), d);
        return view(p);
    }

    // ------------------------------------------------------------ internes

    private Tontine tontine(UUID id) {
        return tontines.findById(id).orElseThrow(() -> new NotFoundException("Tontine introuvable"));
    }

    private Tontine tontineForUpdate(UUID id) {
        return tontines.findByIdForUpdate(id).orElseThrow(() -> new NotFoundException("Tontine introuvable"));
    }

    private UUID lockedTontineId(UUID payoutId) {
        return payouts.findById(payoutId).orElseThrow(() -> new NotFoundException("Distribution introuvable")).getTontineId();
    }

    private Payout lock(UUID id) {
        return payouts.findByIdForUpdate(id).orElseThrow(() -> new NotFoundException("Distribution introuvable"));
    }

    private void requireActive(Tontine t) {
        if (t.getStatus() != TontineStatus.ACTIVE) {
            throw new BusinessRuleException("Cette tontine n'est pas active.");
        }
    }

    private void requireActiveBeneficiary(Payout p) {
        Member m = members.findById(p.getBeneficiaryMemberId()).orElseThrow(() -> new NotFoundException("Membre introuvable"));
        if (m.getStatus() != MemberStatus.ACTIVE) {
            throw new BusinessRuleException("Le bénéficiaire n'est plus un membre actif : annulez cette distribution.");
        }
    }

    private static void requireReason(String reason, String what) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleException("Un motif est obligatoire pour " + what + ".");
        }
    }

    /** Montant réellement encaissé pour le cycle ; le cycle doit être soldé et sans paiement en attente. */
    private long collected(Payout p) {
        List<Installment> cycle = installments.findByTontineIdAndCycleNo(p.getTontineId(), p.getCycleNo()).stream()
                .filter(i -> LIVE.contains(i.getStatus())).toList();
        long missing = cycle.stream().filter(i -> i.getStatus() != InstallmentStatus.PAID).mapToLong(Installment::remaining).sum();
        if (missing > 0) {
            long n = cycle.stream().filter(i -> i.getStatus() != InstallmentStatus.PAID).count();
            throw new BusinessRuleException("Le cycle " + p.getCycleNo() + " n'est pas entièrement collecté : "
                    + n + " cotisation(s) restent à encaisser (" + missing + " FCFA).");
        }
        if (payments.countByCycleAndStatus(p.getTontineId(), p.getCycleNo(), PaymentStatus.PENDING_VERIFICATION) > 0) {
            throw new BusinessRuleException("Des paiements mobiles de ce cycle attendent leur vérification.");
        }
        return cycle.stream().mapToLong(Installment::getAmountPaidXof).sum();
    }

    private static String reference(Payout p) {
        return "VIR-" + LocalDate.now(ZoneOffset.UTC).getYear() + "-" + p.getId().toString().substring(0, 8).toUpperCase();
    }

    private Map<String, Object> details(Payout p, String reason) {
        Map<String, Object> d = new HashMap<>();
        d.put("tontineId", p.getTontineId().toString());
        d.put("cycleNo", p.getCycleNo());
        d.put("beneficiaryMemberId", p.getBeneficiaryMemberId().toString());
        d.put("expectedXof", p.getExpectedXof());
        d.put("status", p.getStatus().name());
        if (reason != null) {
            d.put("reason", reason);
        }
        return d;
    }

    private List<ParticipantView> participantViews(UUID tontineId, boolean onlyActive) {
        List<TontineParticipant> list = participants.findByTontineId(tontineId).stream()
                .filter(p -> !onlyActive || p.getStatus() == ParticipantStatus.ACTIVE).toList();
        Map<UUID, Member> byId = members.findAllById(list.stream().map(TontineParticipant::getMemberId).toList()).stream()
                .collect(Collectors.toMap(Member::getId, m -> m));
        return list.stream()
                .sorted(Comparator.comparing((TontineParticipant p) -> p.getStatus() != ParticipantStatus.ACTIVE)
                        .thenComparing(TontineParticipant::getRotationOrder, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(p -> byId.get(p.getMemberId()).getLastName()))
                .map(p -> new ParticipantView(p, byId.get(p.getMemberId()))).toList();
    }

    private PayoutView view(Payout p) {
        return views(List.of(p)).get(0);
    }

    private List<PayoutView> views(List<Payout> list) {
        Set<UUID> memberIds = list.stream().map(Payout::getBeneficiaryMemberId).collect(Collectors.toSet());
        Set<UUID> userIds = new HashSet<>();
        for (Payout p : list) {
            userIds.add(p.getCreatedBy());
            if (p.getValidatedBy() != null) {
                userIds.add(p.getValidatedBy());
            }
        }
        Map<UUID, Member> mm = members.findAllById(memberIds).stream().collect(Collectors.toMap(Member::getId, m -> m));
        Map<UUID, String> uu = users.findAllById(userIds).stream().collect(Collectors.toMap(AppUser::getId, AppUser::getFullName));
        return list.stream().map(p -> {
            Member m = mm.get(p.getBeneficiaryMemberId());
            return new PayoutView(p, m == null ? "?" : m.getFirstName() + " " + m.getLastName(),
                    uu.getOrDefault(p.getCreatedBy(), "?"),
                    p.getValidatedBy() == null ? null : uu.getOrDefault(p.getValidatedBy(), "?"));
        }).toList();
    }
}
