package sn.mbotaay.service;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.Enums.Direction;
import sn.mbotaay.domain.Enums.EntryType;
import sn.mbotaay.domain.Enums.PaymentMethod;
import sn.mbotaay.domain.Enums.PaymentStatus;
import sn.mbotaay.domain.Enums.PenaltyExemptionStatus;
import sn.mbotaay.domain.Enums.LedgerAccount;
import sn.mbotaay.domain.LedgerEntry;
import sn.mbotaay.domain.Penalty;
import sn.mbotaay.domain.PenaltyPayment;
import sn.mbotaay.repo.LedgerRepository;
import sn.mbotaay.repo.PenaltyPaymentRepository;
import sn.mbotaay.repo.PenaltyRepository;
import sn.mbotaay.repo.PenaltyExemptionRepository;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.security.Role;

@Service
public class PenaltyPaymentService {
    public record PaymentView(UUID id, UUID penaltyId, long amountXof, PaymentMethod method, PaymentStatus status,
                              String providerRef, String receiptNumber, Instant paidAt) {}
    private final PenaltyRepository penalties;
    private final PenaltyPaymentRepository payments;
    private final LedgerRepository ledger;
    private final AuditService audit;
    private final EntityManager em;
    private final PenaltyExemptionRepository exemptions;

    public PenaltyPaymentService(PenaltyRepository penalties, PenaltyPaymentRepository payments, LedgerRepository ledger,
                                 AuditService audit, EntityManager em,PenaltyExemptionRepository exemptions) {
        this.penalties = penalties; this.payments = payments; this.ledger = ledger; this.audit = audit; this.em = em;this.exemptions=exemptions;
    }

    @Transactional(readOnly = true)
    public List<PaymentView> list(UUID penaltyId) {
        return payments.findByPenaltyIdOrderByPaidAtDesc(penaltyId).stream().map(PenaltyPaymentService::view).toList();
    }

    @Transactional
    public PaymentView record(UUID penaltyId, long amount, PaymentMethod method, String reference, AuthPrincipal actor) {
        Penalty p = penalties.findByIdForUpdate(penaltyId).orElseThrow(() -> new Exceptions.NotFoundException("Pénalité introuvable"));
        if (p.getStatus() != sn.mbotaay.domain.Enums.PenaltyStatus.APPLIED)
            throw new Exceptions.BusinessRuleException("Seule une pénalité appliquée peut être encaissée.");
        if(exemptions.existsByPenaltyIdAndStatus(penaltyId,PenaltyExemptionStatus.PENDING))
            throw new Exceptions.BusinessRuleException("Un encaissement est suspendu pendant l'examen d'une demande d'exonération.");
        if (amount <= 0) throw new Exceptions.BusinessRuleException("Le montant doit être positif.");
        long confirmed = payments.sumByPenaltyAndStatus(penaltyId, PaymentStatus.CONFIRMED);
        long pending = payments.sumByPenaltyAndStatus(penaltyId, PaymentStatus.PENDING_VERIFICATION);
        long waived=exemptions.sumByPenaltyAndStatus(penaltyId,PenaltyExemptionStatus.APPROVED);
        long remaining = p.getAmountXof() - confirmed - pending-waived;
        if (amount > remaining) throw new Exceptions.BusinessRuleException("Le montant dépasse le reste à encaisser (" + Math.max(0, remaining) + " FCFA).");
        if (method != PaymentMethod.CASH && (reference == null || reference.isBlank()))
            throw new Exceptions.BusinessRuleException("La référence de transaction mobile est obligatoire.");
        PenaltyPayment pp = new PenaltyPayment();
        pp.setPenaltyId(penaltyId); pp.setAmountXof(amount); pp.setMethod(method); pp.setRecordedBy(actor.userId());
        pp.setProviderRef(reference == null || reference.isBlank() ? null : reference.trim());
        pp.setStatus(method == PaymentMethod.CASH ? PaymentStatus.CONFIRMED : PaymentStatus.PENDING_VERIFICATION);
        if (method == PaymentMethod.CASH) prepareConfirmation(pp, actor.userId());
        payments.saveAndFlush(pp);
        if (method == PaymentMethod.CASH) postEntry(pp, p, actor.userId());
        Map<String,Object> d = details(pp); d.put("tontineId", p.getTontineId().toString());
        audit.log(actor, method == PaymentMethod.CASH ? "PENALTY_PAYMENT_CONFIRMED" : "PENALTY_PAYMENT_RECORDED", "penalty_payment", pp.getId(), d);
        return view(pp);
    }

    @Transactional
    public PaymentView confirm(UUID id, String providerRef, AuthPrincipal actor) {
        PenaltyPayment pp = payments.findById(id).orElseThrow(() -> new Exceptions.NotFoundException("Encaissement introuvable"));
        Penalty p = penalties.findByIdForUpdate(pp.getPenaltyId()).orElseThrow(() -> new Exceptions.NotFoundException("Pénalité introuvable"));
        if (pp.getStatus() != PaymentStatus.PENDING_VERIFICATION) throw new Exceptions.BusinessRuleException("Cet encaissement n'est pas en attente.");
        if (providerRef == null || !providerRef.trim().equalsIgnoreCase(pp.getProviderRef())) throw new Exceptions.BusinessRuleException("La référence ne correspond pas à celle déclarée.");
        pp.setStatus(PaymentStatus.CONFIRMED); prepareConfirmation(pp, actor.userId()); payments.flush(); postEntry(pp, p, actor.userId());
        audit.log(actor, "PENALTY_PAYMENT_CONFIRMED", "penalty_payment", id, details(pp));
        return view(pp);
    }

    @Transactional
    public PaymentView reverse(UUID id, String reason, AuthPrincipal actor) {
        PenaltyPayment pp = payments.findById(id).orElseThrow(() -> new Exceptions.NotFoundException("Encaissement introuvable"));
        if (reason == null || reason.isBlank()) throw new Exceptions.BusinessRuleException("Un motif est obligatoire.");
        if (pp.getStatus() != PaymentStatus.CONFIRMED) throw new Exceptions.BusinessRuleException("Seul un encaissement confirmé peut être contrepassé.");
        if (pp.getRecordedBy().equals(actor.userId()) && actor.role() != Role.ORG_ADMIN)
            throw new Exceptions.BusinessRuleException("La contrepassation doit être faite par une autre personne que l'auteur.");
        LedgerEntry original = ledger.findFirstByPenaltyPaymentIdAndEntryType(id, EntryType.PENALTY)
                .orElseThrow(() -> new IllegalStateException("Écriture comptable introuvable"));
        ledger.save(LedgerEntry.forPenalty(original.getTontineId(), EntryType.REVERSAL, Direction.OUT, pp.getAmountXof(),original.getAccountType(),
                id, original.getMemberId(), original.getId(), pp.getReceiptNumber() + "-REV", "Contrepassation : " + reason.trim(), actor.userId()));
        pp.setStatus(PaymentStatus.REVERSED);
        Map<String,Object> d = details(pp); d.put("reason", reason.trim()); d.put("reversedEntryId", original.getId().toString());
        audit.log(actor, "PENALTY_PAYMENT_REVERSED", "penalty_payment", id, d);
        return view(pp);
    }

    private void prepareConfirmation(PenaltyPayment pp, UUID actorId) {
        pp.setConfirmedBy(actorId); pp.setConfirmedAt(Instant.now());
        if (pp.getReceiptNumber() == null) {
            long n = ((Number) em.createNativeQuery("select nextval('receipt_seq')").getSingleResult()).longValue();
            pp.setReceiptNumber(String.format(java.util.Locale.ROOT, "REC-%d-%06d", LocalDate.now(ZoneOffset.UTC).getYear(), n));
        }
    }
    private void postEntry(PenaltyPayment pp, Penalty p, UUID actorId) {
        LedgerAccount account=pp.getMethod()==PaymentMethod.CASH?LedgerAccount.CASH:LedgerAccount.MOBILE_MONEY;
        ledger.save(LedgerEntry.forPenalty(p.getTontineId(), EntryType.PENALTY, Direction.IN, pp.getAmountXof(),account, pp.getId(),
                p.getMemberId(), null, pp.getReceiptNumber(), "Encaissement pénalité", actorId));
    }
    private static PaymentView view(PenaltyPayment p) { return new PaymentView(p.getId(), p.getPenaltyId(), p.getAmountXof(), p.getMethod(), p.getStatus(), p.getProviderRef(), p.getReceiptNumber(), p.getPaidAt()); }
    private static Map<String,Object> details(PenaltyPayment p) { Map<String,Object> d=new HashMap<>(); d.put("amountXof",p.getAmountXof()); d.put("method",p.getMethod().name()); d.put("status",p.getStatus().name()); if(p.getReceiptNumber()!=null)d.put("receipt",p.getReceiptNumber()); if(p.getProviderRef()!=null)d.put("providerRef",p.getProviderRef()); return d; }
}
