package sn.mbotaay.service;

import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.Enums.ConfirmationSource;
import sn.mbotaay.domain.Enums.Direction;
import sn.mbotaay.domain.Enums.EntryType;
import sn.mbotaay.domain.Enums.InstallmentStatus;
import sn.mbotaay.domain.Enums.PaymentMethod;
import sn.mbotaay.domain.Enums.PaymentStatus;
import sn.mbotaay.domain.Enums.TontineStatus;
import sn.mbotaay.domain.Installment;
import sn.mbotaay.domain.LedgerEntry;
import sn.mbotaay.domain.Payment;
import sn.mbotaay.domain.PaymentAllocation;
import sn.mbotaay.domain.Member;
import sn.mbotaay.domain.Tontine;
import sn.mbotaay.repo.InstallmentRepository;
import sn.mbotaay.repo.LedgerRepository;
import sn.mbotaay.repo.PaymentAllocationRepository;
import sn.mbotaay.repo.PaymentRepository;
import sn.mbotaay.repo.MemberRepository;
import sn.mbotaay.repo.TontineRepository;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.security.Role;
import sn.mbotaay.tenant.TenantContext;
import sn.mbotaay.service.Exceptions.BusinessRuleException;
import sn.mbotaay.service.Exceptions.ConflictException;
import sn.mbotaay.service.Exceptions.NotFoundException;

/**
 * Cœur financier. Chaque méthode est UNE transaction atomique :
 * paiement + échéance + écriture de grand livre + audit réussissent ensemble ou pas du tout.
 */
@Service
public class PaymentService {

    private final InstallmentRepository installments;
    private final PaymentRepository payments;
    private final LedgerRepository ledger;
    private final TontineRepository tontines;
    private final AuditService audit;
    private final EntityManager em;
    private final PaymentAllocationRepository allocations;
    private final MemberRepository members;
    private final NotificationDeliveryService notificationDelivery;

    /** Part d'un paiement sur une échéance (lecture). */
    public record AllocationView(UUID installmentId, int cycleNo, long amountXof) {}
    public record PaymentOption(UUID installmentId, UUID tontineId, UUID memberId, String memberName, String memberNumber,
                                int cycleNo, LocalDate dueDate, long amountDueXof, long amountPaidXof, long remainingXof) {}
    public record PreviewSlice(UUID installmentId, int cycleNo, long amountXof) {}
    public record PaymentPreview(UUID installmentId, long amountXof, long currentCapacityXof,
                                 List<PreviewSlice> allocations, long unappliedCreditXof) {}

    private static final Set<InstallmentStatus> OPEN = Set.of(InstallmentStatus.PENDING, InstallmentStatus.PARTIAL);

    public PaymentService(InstallmentRepository installments, PaymentRepository payments,
                          LedgerRepository ledger, TontineRepository tontines, AuditService audit, EntityManager em,
                          PaymentAllocationRepository allocations, MemberRepository members,
                          NotificationDeliveryService notificationDelivery) {
        this.allocations = allocations;
        this.members = members;
        this.notificationDelivery = notificationDelivery;
        this.installments = installments;
        this.payments = payments;
        this.ledger = ledger;
        this.tontines = tontines;
        this.audit = audit;
        this.em = em;
    }

    /**
     * Enregistre un paiement.
     * - Espèces : confirmé immédiatement (la trésorière a reçu l'argent), reçu émis.
     * - Mobile money : reste PENDING_VERIFICATION. Jamais confirmé sur simple déclaration ou capture d'écran ;
     *   il faut une confirmation de l'opérateur (webhook) ou un rapprochement avec son relevé.
     * - AVANCE : un montant supérieur au reste dû solde les échéances suivantes, puis garde le surplus en crédit
     *   du membre jusqu'à la création de nouvelles échéances.
     */
    @Transactional
    public Payment record(UUID installmentId, long amountXof, PaymentMethod method,
                          String providerRef, String note, AuthPrincipal actor) {
        Installment observed=installments.findById(installmentId).orElseThrow(()->new NotFoundException("Échéance introuvable"));
        lockMemberCredit(observed.getTontineId(),observed.getMemberId());
        Installment inst = lockInstallment(installmentId);
        ensureOpen(inst);
        List<Installment> chain = chainFrom(inst);
        if (amountXof <= 0) throw new BusinessRuleException("Le montant doit être positif.");
        Tontine tontine = tontines.findById(inst.getTontineId())
                .orElseThrow(() -> new NotFoundException("Tontine introuvable"));
        if (tontine.getStatus() != TontineStatus.ACTIVE) {
            throw new BusinessRuleException("Cette tontine n'est pas active : on ne peut pas y enregistrer de paiement.");
        }

        boolean cash = method == PaymentMethod.CASH;
        String ref = normalize(providerRef);
        if (!cash && ref == null) {
            throw new BusinessRuleException(
                    "La référence de transaction de l'opérateur est obligatoire pour un paiement mobile.");
        }
        if (!cash) {
            lockProviderReference(method, ref);
            if (!payments.findByMethodAndProviderRefIgnoreCase(method, ref).isEmpty()) {
                throw new ConflictException("Cette référence opérateur est déjà associée à un paiement.");
            }
        }

        Payment p = new Payment();
        p.setTontineId(inst.getTontineId());
        p.setMemberId(inst.getMemberId());
        p.setInstallmentId(inst.getId());
        p.setAmountXof(amountXof);
        p.setMethod(method);
        p.setConfirmationSource(ConfirmationSource.MANUAL);
        p.setProviderRef(ref);
        p.setNote(note);
        p.setRecordedBy(actor.userId());
        if (cash) {
            p.setStatus(PaymentStatus.CONFIRMED);
            p.setReceiptNumber(nextReceiptNumber());
        } else {
            p.setStatus(PaymentStatus.PENDING_VERIFICATION);
        }
        payments.save(p);

        audit.log(actor, "PAYMENT_RECORDED", "payment", p.getId(), details(p, null));
        if (cash) {
            postContribution(p, chain, actor);
        }
        return p;
    }

    @Transactional(readOnly = true)
    public List<Payment> pendingReconciliation() {
        return payments.findTop500ByStatusOrderByPaidAtAsc(PaymentStatus.PENDING_VERIFICATION);
    }

    @Transactional(readOnly = true)
    public List<PaymentOption> options(UUID tontineId) {
        Tontine t=tontines.findById(tontineId).orElseThrow(()->new NotFoundException("Tontine introuvable"));
        if(t.getStatus()!=TontineStatus.ACTIVE)throw new BusinessRuleException("Les paiements ne sont disponibles que pour une tontine active.");
        List<Installment> open=installments.findByTontineIdOrderByCycleNoAscDueDateAsc(tontineId).stream()
                .filter(i->OPEN.contains(i.getStatus())&&i.remaining()>0).toList();
        Map<UUID,Member> byId=members.findAllById(open.stream().map(Installment::getMemberId).distinct().toList()).stream()
                .collect(Collectors.toMap(Member::getId,m->m));
        return open.stream().map(i->{Member m=byId.get(i.getMemberId());return new PaymentOption(i.getId(),i.getTontineId(),i.getMemberId(),
                m==null?"Membre":m.getFirstName()+" "+m.getLastName(),m==null?"":m.getMemberNumber(),i.getCycleNo(),i.getDueDate(),
                i.getAmountDueXof(),i.getAmountPaidXof(),i.remaining());}).toList();
    }

    @Transactional(readOnly = true)
    public PaymentPreview preview(UUID installmentId,long amountXof) {
        Installment target=installments.findById(installmentId).orElseThrow(()->new NotFoundException("Échéance introuvable"));
        ensureOpen(target);if(amountXof<=0)throw new BusinessRuleException("Le montant doit être positif.");
        List<Installment> chain=new ArrayList<>();chain.add(target);
        chain.addAll(installments.findOpenAfter(target.getTontineId(),target.getMemberId(),target.getCycleNo(),OPEN));
        long capacity=AdvanceAllocator.capacity(chain.stream().mapToLong(Installment::remaining).toArray());
        long applied=Math.min(amountXof,capacity);
        List<PreviewSlice> slices=applied==0?List.of():AdvanceAllocator.allocate(applied,chain.stream().mapToLong(Installment::remaining).toArray())
                .stream().map(s->new PreviewSlice(chain.get(s.index()).getId(),chain.get(s.index()).getCycleNo(),s.amountXof())).toList();
        return new PaymentPreview(installmentId,amountXof,capacity,slices,amountXof-applied);
    }

    /**
     * Confirme un paiement mobile à partir d'une preuve OPÉRATEUR :
     * source OPERATOR_WEBHOOK (appelé par le futur point d'entrée webhook signé)
     * ou RECONCILIATION (une personne habilitée compare avec le relevé officiel de l'opérateur).
     * La référence fournie doit correspondre à celle déclarée à la saisie.
     */
    @Transactional
    public Payment confirmFromOperator(UUID paymentId, String operatorRef, ConfirmationSource source, AuthPrincipal actor) {
        if (source == ConfirmationSource.MANUAL) {
            throw new IllegalArgumentException("Une confirmation doit provenir de l'opérateur ou d'un rapprochement");
        }
        Payment p = payments.findByIdForUpdate(paymentId).orElseThrow(() -> new NotFoundException("Paiement introuvable"));
        if (p.getStatus() != PaymentStatus.PENDING_VERIFICATION) {
            throw new BusinessRuleException("Ce paiement n'est pas en attente de vérification.");
        }
        String expected = normalize(p.getProviderRef());
        String given = normalize(operatorRef);
        if (expected == null || !expected.equalsIgnoreCase(given)) {
            throw new BusinessRuleException("La référence ne correspond pas à celle déclarée pour ce paiement.");
        }
        if (payments.findByMethodAndProviderRefIgnoreCase(p.getMethod(), expected).stream()
                .anyMatch(existing -> !existing.getId().equals(p.getId()))) {
            throw new ConflictException("Cette référence est ambiguë : vérifiez les paiements avant le rapprochement.");
        }

        // L'échéance visée a pu être soldée entre-temps : le paiement s'applique alors aux échéances suivantes.
        lockMemberCredit(p.getTontineId(),p.getMemberId());
        Installment inst = lockInstallment(p.getInstallmentId());
        List<Installment> chain = chainFrom(inst);

        p.setConfirmationSource(source);
        p.setStatus(PaymentStatus.CONFIRMED);
        p.setReceiptNumber(nextReceiptNumber());
        postContribution(p, chain, actor);
        return p;
    }

    /**
     * Contrepasse un paiement confirmé : le paiement passe à REVERSED, l'échéance est rouverte et une écriture
     * inverse est AJOUTÉE au grand livre. L'écriture d'origine n'est jamais touchée.
     */
    @Transactional
    public Payment reverse(UUID paymentId, String reason, AuthPrincipal actor) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleException("Un motif est obligatoire pour contrepasser un paiement.");
        }
        Payment p = payments.findByIdForUpdate(paymentId).orElseThrow(() -> new NotFoundException("Paiement introuvable"));

        // Contrôle « quatre yeux » : on ne contrepasse pas son propre enregistrement (sauf administrateur).
        if (p.getRecordedBy().equals(actor.userId()) && actor.role() != Role.ORG_ADMIN) {
            throw new BusinessRuleException("Un paiement doit être contrepassé par une autre personne que son auteur.");
        }
        if (p.getStatus() != PaymentStatus.CONFIRMED) {
            throw new BusinessRuleException("Seul un paiement confirmé peut être contrepassé.");
        }

        // Toutes les échéances touchées par ce paiement sont verrouillées (dans l'ordre des cycles) : le verrou sérialise
        // aussi les contrepassations. Anciens paiements (avant les avances) : une seule échéance, le montant entier.
        lockMemberCredit(p.getTontineId(),p.getMemberId());
        List<PaymentAllocation> parts = allocations.findByPaymentId(p.getId());
        Map<UUID, Long> toUndo = new java.util.LinkedHashMap<>();
        if (parts.isEmpty() && !p.isAllocationRecorded()) {
            toUndo.put(p.getInstallmentId(), p.getAmountXof());
        } else {
            parts.forEach(a -> toUndo.put(a.getInstallmentId(), a.getAmountXof()));
        }
        List<Installment> touched = toUndo.isEmpty()?List.of():installments.findAllByIdForUpdate(toUndo.keySet());
        if (touched.size() != toUndo.size()) {
            throw new NotFoundException("Échéance introuvable");
        }
        LedgerEntry original = ledger.findFirstByPaymentIdAndEntryType(p.getId(), EntryType.CONTRIBUTION)
                .orElseThrow(() -> new IllegalStateException("Écriture comptable introuvable pour le paiement " + p.getId()));

        ledger.save(LedgerEntry.forPayment(p.getTontineId(), EntryType.REVERSAL, Direction.OUT, p.getAmountXof(),
                p.getMethod(),p.getId(), p.getMemberId(), original.getId(), p.getReceiptNumber() + "-REV",
                "Contrepassation : " + reason.trim(), actor.userId()));
        touched.forEach(i -> i.undoPayment(toUndo.get(i.getId())));
        p.setStatus(PaymentStatus.REVERSED);

        Map<String, Object> d = details(p, null);
        d.put("reason", reason.trim());
        d.put("reversedEntryId", original.getId().toString());
        audit.log(actor, "PAYMENT_REVERSED", "payment", p.getId(), d);
        return p;
    }

    // ---------------------------------------------------------------- internes

    /** Répartit le paiement sur les échéances (la visée d'abord, puis les suivantes) : UNE écriture comptable du montant total. */
    private void postContribution(Payment p, List<Installment> chain, AuthPrincipal actor) {
        long capacity=AdvanceAllocator.capacity(chain.stream().mapToLong(Installment::remaining).toArray());
        long applied=Math.min(p.getAmountXof(),capacity);
        List<AdvanceAllocator.Slice> slices = applied==0?List.of():AdvanceAllocator.allocate(applied,
                chain.stream().mapToLong(Installment::remaining).toArray());
        List<Integer> cycles = new ArrayList<>();
        for (AdvanceAllocator.Slice s : slices) {
            Installment i = chain.get(s.index());
            i.applyPayment(s.amountXof());
            allocations.save(new PaymentAllocation(p.getId(), i.getId(), s.amountXof()));
            cycles.add(i.getCycleNo());
        }
        p.setAllocationRecorded(true);
        String label = cycles.isEmpty()?"Crédit de cotisation en attente d'échéances":"Cotisation cycle " + cycles.get(0);
        if (cycles.size() > 1) {
            label += " (+ avance sur cycle" + (cycles.size() > 2 ? "s " : " ")
                    + cycles.subList(1, cycles.size()).stream().map(String::valueOf).collect(Collectors.joining(", ")) + ")";
        }
        ledger.save(LedgerEntry.forPayment(p.getTontineId(), EntryType.CONTRIBUTION, Direction.IN, p.getAmountXof(),
                p.getMethod(),p.getId(), p.getMemberId(), null, p.getReceiptNumber(), label, actor.userId()));
        Map<String, Object> d = details(p, p.getConfirmationSource().name());
        d.put("cycles", cycles.toString());
        if (cycles.size() > 1) {
            d.put("advanceXof", p.getAmountXof() - slices.get(0).amountXof());
        }
        if(p.getAmountXof()>applied)d.put("unappliedCreditXof",p.getAmountXof()-applied);
        audit.log(actor, "PAYMENT_CONFIRMED", "payment", p.getId(), d);
        notificationDelivery.deliver(new NotificationMessage(p.getMemberId(), "Cotisation confirmée",
                "Votre paiement de " + money(p.getAmountXof()) + " a été confirmé. Reçu : " + p.getReceiptNumber() + ".",
                "payment:" + p.getId() + ":confirmed"));
    }

    /** Comment un paiement a été réparti (vide tant qu'un paiement mobile n'est pas confirmé). */
    @Transactional(readOnly = true)
    public List<AllocationView> allocationsOf(UUID paymentId) {
        List<PaymentAllocation> parts = allocations.findByPaymentId(paymentId);
        Map<UUID, Installment> byId = installments.findAllById(parts.stream().map(PaymentAllocation::getInstallmentId).toList())
                .stream().collect(Collectors.toMap(Installment::getId, i -> i));
        return parts.stream()
                .map(a -> new AllocationView(a.getInstallmentId(), byId.get(a.getInstallmentId()).getCycleNo(), a.getAmountXof()))
                .sorted(java.util.Comparator.comparingInt(AllocationView::cycleNo))
                .toList();
    }

    private Installment lockInstallment(UUID id) {
        return installments.findByIdForUpdate(id).orElseThrow(() -> new NotFoundException("Échéance introuvable"));
    }

    /** L'échéance choisie par la personne qui saisit doit être ouverte. */
    private void ensureOpen(Installment inst) {
        if (inst.getStatus() == InstallmentStatus.CANCELLED || inst.getStatus() == InstallmentStatus.PAID) {
            throw new BusinessRuleException("Cette échéance est déjà soldée ou annulée.");
        }
    }

    /** L'échéance visée (si encore ouverte) puis les suivantes ouvertes du même membre, verrouillées dans l'ordre des cycles. */
    private List<Installment> chainFrom(Installment target) {
        List<Installment> chain = new ArrayList<>();
        if (OPEN.contains(target.getStatus())) {
            chain.add(target);
        }
        chain.addAll(installments.findOpenAfterForUpdate(target.getTontineId(), target.getMemberId(), target.getCycleNo(), OPEN));
        return chain;
    }

    @Transactional(readOnly = true)
    public long unappliedCreditOf(Payment p) {
        if(p.getStatus()!=PaymentStatus.CONFIRMED||!p.isAllocationRecorded())return 0;
        return Math.max(0,p.getAmountXof()-allocations.sumByPaymentId(p.getId()));
    }

    private void lockMemberCredit(UUID tontineId,UUID memberId) {
        em.createNativeQuery("select pg_advisory_xact_lock(hashtextextended(:k,0))")
                .setParameter("k","member-credit|"+tontineId+"|"+memberId).getSingleResult();
    }

    /** Sérialise la vérification d'unicité, y compris quand la casse diffère. */
    private void lockProviderReference(PaymentMethod method, String providerRef) {
        em.createNativeQuery("select pg_advisory_xact_lock(hashtextextended(:k,0))")
                .setParameter("k", "payment-provider-ref|" + TenantContext.requireTenantId() + "|"
                        + method.name() + "|" + providerRef.toLowerCase(Locale.ROOT))
                .getSingleResult();
    }

    private String nextReceiptNumber() {
        long n = ((Number) em.createNativeQuery("select nextval('receipt_seq')").getSingleResult()).longValue();
        return String.format(Locale.ROOT, "REC-%d-%06d", LocalDate.now(ZoneOffset.UTC).getYear(), n);
    }

    private static String normalize(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String money(long value) { return String.format(Locale.FRANCE, "%,d FCFA", value).replace('\u202f', ' '); }

    private static Map<String, Object> details(Payment p, String source) {
        Map<String, Object> d = new HashMap<>();
        d.put("amountXof", p.getAmountXof());
        d.put("method", p.getMethod().name());
        d.put("installmentId", p.getInstallmentId().toString());
        if (p.getReceiptNumber() != null) {
            d.put("receipt", p.getReceiptNumber());
        }
        if (source != null) {
            d.put("source", source);
        }
        return d;
    }
}
