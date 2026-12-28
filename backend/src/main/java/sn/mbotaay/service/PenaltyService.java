package sn.mbotaay.service;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.AppUser;
import sn.mbotaay.domain.Enums.InstallmentStatus;
import sn.mbotaay.domain.Enums.PenaltyStatus;
import sn.mbotaay.domain.Enums.PenaltyExemptionStatus;
import sn.mbotaay.domain.Enums.PaymentStatus;
import sn.mbotaay.domain.Enums.TontineStatus;
import sn.mbotaay.domain.Installment;
import sn.mbotaay.domain.Member;
import sn.mbotaay.domain.Penalty;
import sn.mbotaay.domain.PenaltyRule;
import sn.mbotaay.domain.Tontine;
import sn.mbotaay.repo.InstallmentRepository;
import sn.mbotaay.repo.MemberRepository;
import sn.mbotaay.repo.PenaltyRepository;
import sn.mbotaay.repo.PenaltyExemptionRepository;
import sn.mbotaay.repo.PenaltyPaymentRepository;
import sn.mbotaay.repo.TontineRepository;
import sn.mbotaay.repo.UserRepository;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.Exceptions.BusinessRuleException;
import sn.mbotaay.service.Exceptions.ConflictException;
import sn.mbotaay.service.Exceptions.NotFoundException;

/**
 * Pénalités de retard : calcul automatique (tâche planifiée, ou à la demande), validation par un responsable,
 * exonération motivée décidée par une AUTRE personne. Les montants suivent la règle de la tontine
 * ({@link PenaltyCalculator}) ; une pénalité validée est figée. Son encaissement est géré séparément et écrit au grand livre.
 */
@Service
public class PenaltyService {

    private static final Set<InstallmentStatus> OPEN = Set.of(InstallmentStatus.PENDING, InstallmentStatus.PARTIAL);

    public record RunResult(boolean skipped, int created, int refreshed) {}

    public record PenaltyView(UUID id, UUID tontineId, String tontineName, UUID memberId, String memberName, int cycleNo,
                              LocalDate dueDate, int lateDays, long amountXof, PenaltyStatus status, LocalDate calculatedOn,
                              Instant validatedAt, String exemptionReason, UUID exemptionRequestedBy, String exemptionRequestedByName,
                              Instant exemptionRequestedAt,long paidXof,long waivedXof,long remainingXof,long pendingExemptionAmountXof) {}

    private final PenaltyRepository penalties;
    private final TontineRepository tontines;
    private final InstallmentRepository installments;
    private final MemberRepository members;
    private final UserRepository users;
    private final AuditService audit;
    private final EntityManager em;
    private final PenaltyPaymentRepository paymentRows;
    private final PenaltyExemptionRepository exemptionRows;

    public PenaltyService(PenaltyRepository penalties, TontineRepository tontines, InstallmentRepository installments,
                          MemberRepository members, UserRepository users, AuditService audit, EntityManager em,
                          PenaltyPaymentRepository paymentRows,PenaltyExemptionRepository exemptionRows) {
        this.penalties = penalties;
        this.tontines = tontines;
        this.installments = installments;
        this.members = members;
        this.users = users;
        this.audit = audit;
        this.em = em;
        this.paymentRows=paymentRows;this.exemptionRows=exemptionRows;
    }

    // ------------------------------------------------------------------ calcul

    /**
     * Calcule les pénalités de l'association COURANTE (le tenant vient du contexte) à la date donnée.
     * Idempotent : une échéance n'a jamais qu'une pénalité (contrainte UNIQUE) ; un verrou empêche deux exécutions
     * simultanées (deux instances du backend) de se marcher dessus.
     */
    @Transactional
    public RunResult computeForCurrentTenant(LocalDate today, AuthPrincipal actor) {
        UUID org = sn.mbotaay.tenant.TenantContext.requireTenantId();
        Boolean locked = (Boolean) em.createNativeQuery("select pg_try_advisory_xact_lock(hashtextextended(:k, 0))")
                .setParameter("k", "penalties|" + org).getSingleResult();
        if (!Boolean.TRUE.equals(locked)) {
            return new RunResult(true, 0, 0);
        }
        int created = 0;
        int refreshed = 0;
        for (Tontine t : tontines.findByStatus(TontineStatus.ACTIVE)) {
            PenaltyRule rule = t.getPenaltyRule();
            if (rule == null) {
                continue;
            }
            List<Installment> late = installments.findOverdueOpen(t.getId(), OPEN, today);
            Map<UUID, Penalty> existing = penalties.findByInstallmentIdIn(late.stream().map(Installment::getId).toList()).stream()
                    .collect(Collectors.toMap(Penalty::getInstallmentId, Function.identity()));
            for (Installment i : late) {
                long amount = PenaltyCalculator.compute(i.remaining(), i.getDueDate(), today, rule);
                Penalty p = existing.get(i.getId());
                int lateDays = PenaltyRules.lateDays(i.getDueDate(), today, rule);
                switch (PenaltyRules.plan(p == null ? null : p.getStatus(), amount)) {
                    case CREATE -> {
                        penalties.save(new Penalty(t.getId(), i.getMemberId(), i.getId(), amount, lateDays, today, rule));
                        created++;
                    }
                    case REFRESH -> {
                        if (p.getAmountXof() != amount || p.getLateDays() != lateDays) {
                            p.refresh(amount, lateDays, today, rule);
                            refreshed++;
                        }
                    }
                    case NONE -> { }
                }
            }
        }
        if (created > 0 || refreshed > 0) {
            Map<String, Object> d = new HashMap<>();
            d.put("date", today.toString());
            d.put("created", created);
            d.put("refreshed", refreshed);
            audit.log(actor, "PENALTIES_COMPUTED", "penalty", null, d);
        }
        return new RunResult(false, created, refreshed);
    }

    // --------------------------------------------------------------- décisions

    /** Valide la pénalité : son montant est figé. expectedAmountXof protège d'un recalcul survenu entre l'affichage et le clic. */
    @Transactional
    public PenaltyView validate(UUID id, long expectedAmountXof, AuthPrincipal actor) {
        Penalty p = lock(id);
        PenaltyRules.requireProposed(p.getStatus());
        if (p.getAmountXof() != expectedAmountXof) {
            throw new ConflictException("Le montant a été recalculé (" + p.getAmountXof() + " FCFA). Rechargez la liste avant de valider.");
        }
        p.validate(actor.userId());
        Map<String, Object> d = details(p);
        audit.log(actor, "PENALTY_VALIDATED", "penalty", p.getId(), d);
        return view(p);
    }

    @Transactional
    public PenaltyView requestExemption(UUID id, String reason, AuthPrincipal actor) {
        Penalty p = lock(id);
        PenaltyRules.requireProposed(p.getStatus());
        String r = PenaltyRules.requireReason(reason);
        p.requestExemption(r, actor.userId());
        Map<String, Object> d = details(p);
        d.put("reason", r);
        audit.log(actor, "PENALTY_EXEMPTION_REQUESTED", "penalty", p.getId(), d);
        return view(p);
    }

    @Transactional
    public PenaltyView approveExemption(UUID id, AuthPrincipal actor) {
        Penalty p = lock(id);
        PenaltyRules.requireExemptionRequested(p.getStatus());
        PenaltyRules.requireDifferentPerson(p.getExemptionRequestedBy(), actor.userId());
        p.approveExemption(actor.userId());
        Map<String, Object> d = details(p);
        d.put("reason", p.getExemptionReason());
        audit.log(actor, "PENALTY_EXEMPTED", "penalty", p.getId(), d);
        return view(p);
    }

    @Transactional
    public PenaltyView rejectExemption(UUID id, String note, AuthPrincipal actor) {
        Penalty p = lock(id);
        PenaltyRules.requireExemptionRequested(p.getStatus());
        String n = PenaltyRules.requireReason(note);
        Map<String, Object> d = details(p);
        d.put("requestedReason", p.getExemptionReason());
        d.put("rejectionNote", n);
        p.rejectExemption();
        audit.log(actor, "PENALTY_EXEMPTION_REJECTED", "penalty", p.getId(), d);
        return view(p);
    }

    // ----------------------------------------------------------------- lecture

    @Transactional(readOnly = true)
    public List<PenaltyView> list(PenaltyStatus status) {
        List<Penalty> found = status == null ? penalties.findTop500ByOrderByUpdatedAtDesc()
                : penalties.findTop500ByStatusOrderByUpdatedAtDesc(status);
        return views(found);
    }

    // ---------------------------------------------------------------- internes

    private Penalty lock(UUID id) {
        return penalties.findByIdForUpdate(id).orElseThrow(() -> new NotFoundException("Pénalité introuvable"));
    }

    private PenaltyView view(Penalty p) {
        return views(List.of(p)).get(0);
    }

    private List<PenaltyView> views(List<Penalty> list) {
        if(list.isEmpty())return List.of();
        List<UUID> ids=list.stream().map(Penalty::getId).toList();
        Map<UUID,long[]> paidByPenalty=new HashMap<>();
        paymentRows.totalsByPenaltyIds(ids).forEach(row->{
            long[] total=paidByPenalty.computeIfAbsent((UUID)row[0],k->new long[2]);
            PaymentStatus status=(PaymentStatus)row[1];if(status==PaymentStatus.CONFIRMED)total[0]=((Number)row[2]).longValue();
            else if(status==PaymentStatus.PENDING_VERIFICATION)total[1]=((Number)row[2]).longValue();
        });
        Map<UUID,long[]> exemptionsByPenalty=new HashMap<>();
        exemptionRows.totalsByPenaltyIds(ids).forEach(row->{
            long[] total=exemptionsByPenalty.computeIfAbsent((UUID)row[0],k->new long[2]);
            PenaltyExemptionStatus status=(PenaltyExemptionStatus)row[1];if(status==PenaltyExemptionStatus.APPROVED)total[0]=((Number)row[2]).longValue();
            else if(status==PenaltyExemptionStatus.PENDING)total[1]=((Number)row[2]).longValue();
        });
        Map<UUID, String> tontineNames = tontines.findAllById(list.stream().map(Penalty::getTontineId).distinct().toList()).stream()
                .collect(Collectors.toMap(Tontine::getId, Tontine::getName));
        Map<UUID, String> memberNames = members.findAllById(list.stream().map(Penalty::getMemberId).distinct().toList()).stream()
                .collect(Collectors.toMap(Member::getId, m -> m.getFirstName() + " " + m.getLastName()));
        Map<UUID, Installment> inst = installments.findAllById(list.stream().map(Penalty::getInstallmentId).toList()).stream()
                .collect(Collectors.toMap(Installment::getId, Function.identity()));
        Map<UUID, String> userNames = users.findAllById(list.stream().map(Penalty::getExemptionRequestedBy)
                        .filter(java.util.Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(AppUser::getId, AppUser::getFullName));
        return list.stream().map(p -> {
            Installment i = inst.get(p.getInstallmentId());
            long[] money=paidByPenalty.getOrDefault(p.getId(),new long[2]);long[] waiver=exemptionsByPenalty.getOrDefault(p.getId(),new long[2]);
            long remaining=Math.max(0,p.getAmountXof()-money[0]-money[1]-waiver[0]);
            return new PenaltyView(p.getId(), p.getTontineId(), tontineNames.getOrDefault(p.getTontineId(), "?"), p.getMemberId(),
                    memberNames.getOrDefault(p.getMemberId(), "?"), i == null ? 0 : i.getCycleNo(), i == null ? null : i.getDueDate(),
                    p.getLateDays(), p.getAmountXof(), p.getStatus(), p.getCalculatedOn(), p.getValidatedAt(), p.getExemptionReason(),
                    p.getExemptionRequestedBy(), userNames.get(p.getExemptionRequestedBy()), p.getExemptionRequestedAt(),
                    money[0],waiver[0],remaining,waiver[1]);
        }).toList();
    }

    private static Map<String, Object> details(Penalty p) {
        Map<String, Object> d = new HashMap<>();
        d.put("amountXof", p.getAmountXof());
        d.put("lateDays", p.getLateDays());
        d.put("installmentId", p.getInstallmentId().toString());
        return d;
    }
}
