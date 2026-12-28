package sn.mbotaay.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.Enums.InstallmentStatus;
import sn.mbotaay.domain.Enums.PaymentStatus;
import sn.mbotaay.domain.Enums.PayoutStatus;
import sn.mbotaay.domain.Enums.PenaltyExemptionStatus;
import sn.mbotaay.domain.Payment;
import sn.mbotaay.domain.Payout;
import sn.mbotaay.domain.Installment;
import sn.mbotaay.domain.Member;
import sn.mbotaay.domain.Tontine;
import sn.mbotaay.repo.InstallmentRepository;
import sn.mbotaay.repo.MemberRepository;
import sn.mbotaay.repo.PaymentRepository;
import sn.mbotaay.repo.PayoutRepository;
import sn.mbotaay.repo.PenaltyPaymentRepository;
import sn.mbotaay.repo.PenaltyExemptionRepository;
import sn.mbotaay.repo.TontineRepository;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.web.MeDtos.MyInstallment;
import sn.mbotaay.web.MeDtos.MyPayment;
import sn.mbotaay.web.MeDtos.MyPayout;
import sn.mbotaay.web.MeDtos.MySpaceResponse;
import sn.mbotaay.web.MeDtos.CommunityContribution;
import sn.mbotaay.web.MeDtos.CommunityContributionPage;

/** Les cotisations d'un membre, lues UNIQUEMENT à partir de la fiche reliée à son compte (jamais d'un identifiant envoyé). */
@Service
public class MySpaceService {

    private static final ZoneId DAKAR = ZoneId.of("Africa/Dakar");

    private final MemberRepository members;
    private final InstallmentRepository installments;
    private final TontineRepository tontines;
    private final PaymentRepository payments;
    private final PayoutRepository payouts;
    private final sn.mbotaay.repo.PaymentAllocationRepository allocations;
    private final sn.mbotaay.repo.PenaltyRepository penaltyRepo;
    private final PenaltyPaymentRepository penaltyPayments;
    private final PenaltyExemptionRepository penaltyExemptions;

    public MySpaceService(MemberRepository members, InstallmentRepository installments, TontineRepository tontines,
                          PaymentRepository payments, PayoutRepository payouts,
                          sn.mbotaay.repo.PaymentAllocationRepository allocations, sn.mbotaay.repo.PenaltyRepository penaltyRepo,
                          PenaltyPaymentRepository penaltyPayments,PenaltyExemptionRepository penaltyExemptions) {
        this.allocations = allocations;
        this.penaltyRepo = penaltyRepo;
        this.penaltyPayments=penaltyPayments;this.penaltyExemptions=penaltyExemptions;
        this.payments = payments;
        this.payouts = payouts;
        this.members = members;
        this.installments = installments;
        this.tontines = tontines;
    }

    @Transactional(readOnly = true)
    public MySpaceResponse space(AuthPrincipal actor) {
        Optional<Member> found = members.findByUserId(actor.userId());
        if (found.isEmpty()) {
            return new MySpaceResponse(false, null, null, 0, 0, 0, List.of(), List.of(), List.of(), List.of(), 0);
        }
        Member m = found.get();
        List<Installment> mine = installments.findByMemberIdOrderByDueDateAscCycleNoAsc(m.getId()).stream()
                .filter(i -> i.getStatus() != InstallmentStatus.CANCELLED).toList();
        // « Mes paiements » : on masque les échecs techniques (FAILED), on garde les contrepassés pour la transparence.
        List<Payment> myPayments = payments.findByMemberIdOrderByPaidAtDesc(m.getId()).stream()
                .filter(p -> p.getStatus() != PaymentStatus.FAILED).toList();
        // « Mes tours » : les tours annulés sont masqués ; les étapes internes (planifié, en validation, validé) sont
        // présentées au membre comme un simple « Prévu », seul le versement effectif (PAID) est distingué.
        List<Payout> myPayouts = payouts.findByBeneficiaryMemberIdOrderByCycleNoAsc(m.getId()).stream()
                .filter(p -> p.getStatus() != PayoutStatus.CANCELLED).toList();
        Map<UUID, Installment> installmentById = mine.stream().collect(Collectors.toMap(Installment::getId, i -> i, (a, b) -> a));
        java.util.Set<UUID> tontineIds = new java.util.HashSet<>(mine.stream().map(Installment::getTontineId).toList());
        myPayments.forEach(p -> tontineIds.add(p.getTontineId()));
        myPayouts.forEach(p -> tontineIds.add(p.getTontineId()));
        Map<UUID, String> names = tontines.findAllById(tontineIds).stream()
                .collect(Collectors.toMap(Tontine::getId, Tontine::getName));
        LocalDate today = LocalDate.now(DAKAR);
        long due = 0;
        long paid = 0;
        long overdue = 0;
        List<MyInstallment> rows = new java.util.ArrayList<>();
        for (Installment i : mine) {
            boolean late = i.getStatus() != InstallmentStatus.PAID && i.getDueDate().isBefore(today);
            due += i.getAmountDueXof();
            paid += i.getAmountPaidXof();
            if (late) {
                overdue += i.remaining();
            }
            if (java.time.YearMonth.from(i.getDueDate()).equals(java.time.YearMonth.from(today))) rows.add(new MyInstallment(i.getId(), i.getTontineId(), names.getOrDefault(i.getTontineId(), "?"), i.getCycleNo(), i.getDueDate(),
                    i.getAmountDueXof(), i.getAmountPaidXof(), i.remaining(), i.getStatus(), late));
        }
        // Répartition des paiements (avances) ; les paiements d'avant les avances n'ont qu'une échéance, celle du paiement.
        Map<UUID, List<sn.mbotaay.domain.PaymentAllocation>> partsByPayment = allocations
                .findByPaymentIdIn(myPayments.stream().map(Payment::getId).toList()).stream()
                .collect(Collectors.groupingBy(sn.mbotaay.domain.PaymentAllocation::getPaymentId));
        paid += myPayments.stream().filter(p->p.getStatus()==PaymentStatus.CONFIRMED&&p.isAllocationRecorded())
                .mapToLong(p->Math.max(0,p.getAmountXof()-partsByPayment.getOrDefault(p.getId(),List.of()).stream()
                        .mapToLong(sn.mbotaay.domain.PaymentAllocation::getAmountXof).sum())).sum();
        Map<UUID, Integer> cycleOf = new java.util.HashMap<>();
        installments.findAllById(partsByPayment.values().stream().flatMap(List::stream)
                .map(sn.mbotaay.domain.PaymentAllocation::getInstallmentId).distinct().toList())
                .forEach(i -> cycleOf.put(i.getId(), i.getCycleNo()));
        List<MyPayment> paymentRows = myPayments.stream().map(p -> {
            List<sn.mbotaay.domain.PaymentAllocation> parts = partsByPayment.getOrDefault(p.getId(), List.of());
            List<Integer> cycles;
            long advance = 0;
            if (parts.isEmpty()) {
                Installment inst = p.getInstallmentId() == null ? null : installmentById.get(p.getInstallmentId());
                cycles = inst == null ? List.of() : List.of(inst.getCycleNo());
            } else {
                cycles = parts.stream().map(a -> cycleOf.get(a.getInstallmentId())).sorted().toList();
                advance = parts.stream().filter(a -> !a.getInstallmentId().equals(p.getInstallmentId())).mapToLong(sn.mbotaay.domain.PaymentAllocation::getAmountXof).sum();
            }
            long credit=p.getStatus()==PaymentStatus.CONFIRMED&&p.isAllocationRecorded()
                    ?Math.max(0,p.getAmountXof()-parts.stream().mapToLong(sn.mbotaay.domain.PaymentAllocation::getAmountXof).sum()):0;
            return new MyPayment(p.getId(), p.getTontineId(), names.getOrDefault(p.getTontineId(), "?"), cycles, advance,credit,
                    p.getAmountXof(), p.getMethod(), p.getStatus(), p.getReceiptNumber(), p.getPaidAt());
        }).toList();
        List<MyPayout> payoutRows = myPayouts.stream().map(p -> {
            boolean paidOut = p.getStatus() == PayoutStatus.PAID;
            return new MyPayout(p.getId(), names.getOrDefault(p.getTontineId(), "?"), p.getCycleNo(),
                    paidOut ? PayoutStatus.PAID : PayoutStatus.PLANNED,
                    paidOut && p.getDistributedXof() != null ? p.getDistributedXof() : p.getExpectedXof(), p.getDistributedAt());
        }).toList();
        // Pénalités VALIDÉES seulement : une proposition automatique ou une exonération n'est pas une dette du membre.
        List<sn.mbotaay.domain.Penalty> applied = penaltyRepo.findByMemberIdAndStatusOrderByCreatedAtDesc(m.getId(), sn.mbotaay.domain.Enums.PenaltyStatus.APPLIED);
        Map<UUID, Installment> penaltyInstallments = installments.findAllById(applied.stream().map(sn.mbotaay.domain.Penalty::getInstallmentId).toList())
                .stream().collect(Collectors.toMap(Installment::getId, i -> i));
        Map<UUID, String> penaltyTontines = tontines.findAllById(applied.stream().map(sn.mbotaay.domain.Penalty::getTontineId).distinct().toList())
                .stream().collect(Collectors.toMap(Tontine::getId, Tontine::getName));
        List<UUID> penaltyIds=applied.stream().map(sn.mbotaay.domain.Penalty::getId).toList();
        Map<UUID,Long> collectedByPenalty=new java.util.HashMap<>();
        penaltyPayments.totalsByPenaltyIds(penaltyIds).stream().filter(x->x[1]==PaymentStatus.CONFIRMED)
                .forEach(x->collectedByPenalty.put((UUID)x[0],((Number)x[2]).longValue()));
        Map<UUID,Long> waivedByPenalty=new java.util.HashMap<>();
        penaltyExemptions.totalsByPenaltyIds(penaltyIds).stream().filter(x->x[1]==PenaltyExemptionStatus.APPROVED)
                .forEach(x->waivedByPenalty.put((UUID)x[0],((Number)x[2]).longValue()));
        List<sn.mbotaay.web.MeDtos.MyPenalty> penaltyRows = applied.stream().map(p -> {
            long collected=collectedByPenalty.getOrDefault(p.getId(),0L),waived=waivedByPenalty.getOrDefault(p.getId(),0L);
            long remaining=Math.max(0,p.getAmountXof()-collected-waived);
            return new sn.mbotaay.web.MeDtos.MyPenalty(p.getId(),
                penaltyTontines.getOrDefault(p.getTontineId(), "?"),
                penaltyInstallments.containsKey(p.getInstallmentId()) ? penaltyInstallments.get(p.getInstallmentId()).getCycleNo() : 0,
                p.getLateDays(), p.getAmountXof(),collected,waived,remaining,p.getValidatedAt());}).toList();
        return new MySpaceResponse(true, m.getFirstName() + " " + m.getLastName(), m.getMemberNumber(), due, paid, overdue,
                rows, paymentRows, payoutRows, penaltyRows, penaltyRows.stream().mapToLong(sn.mbotaay.web.MeDtos.MyPenalty::remainingXof).sum());
    }

    @Transactional(readOnly = true)
    public sn.mbotaay.web.MeDtos.CommunityInstallmentPage communityMonth(AuthPrincipal actor, int page, int size) {
        if (actor.organizationId() == null || members.findByUserId(actor.userId()).isEmpty())
            return new sn.mbotaay.web.MeDtos.CommunityInstallmentPage(List.of(), 0, 0, 0);
        LocalDate start = LocalDate.now(DAKAR).withDayOfMonth(1);
        var result = installments.currentMonth(actor.organizationId(), start, start.plusMonths(1), InstallmentStatus.CANCELLED,
                PageRequest.of(Math.max(0, Math.min(page, 100000)), Math.max(1, Math.min(size, 50))));
        var memberNames = members.findAllById(result.getContent().stream().map(Installment::getMemberId).distinct().toList())
                .stream().collect(Collectors.toMap(Member::getId, java.util.function.Function.identity()));
        var names = tontines.findAllById(result.getContent().stream().map(Installment::getTontineId).distinct().toList())
                .stream().collect(Collectors.toMap(Tontine::getId, Tontine::getName));
        var rows = result.getContent().stream().filter(i -> memberNames.containsKey(i.getMemberId())).map(i -> {
            Member m = memberNames.get(i.getMemberId());
            return new sn.mbotaay.web.MeDtos.CommunityInstallment(m.getFirstName() + " " + m.getLastName(), m.getMemberNumber(),
                    names.getOrDefault(i.getTontineId(), "?"), i.getCycleNo(), i.getDueDate(), i.getAmountDueXof(), i.getAmountPaidXof(), i.getStatus());
        }).toList();
        return new sn.mbotaay.web.MeDtos.CommunityInstallmentPage(rows, result.getTotalElements(), result.getNumber(), result.getTotalPages());
    }

    /** Consultation en lecture seule des cotisations de l'association liée au compte membre. */
    @Transactional(readOnly = true)
    public CommunityContributionPage communityContributions(AuthPrincipal actor, int requestedPage, int requestedSize) {
        if (members.findByUserId(actor.userId()).isEmpty()) {
            return new CommunityContributionPage(false, List.of(), 0, 0, 25, 0);
        }
        int page = Math.max(0, Math.min(requestedPage, 100_000));
        int size = Math.max(1, Math.min(requestedSize, 50));
        var result = payments.findCommunityContributions(PaymentStatus.FAILED,
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "paidAt")));
        List<CommunityContribution> rows = result.getContent().stream().map(row -> new CommunityContribution(
                row.getId(), row.getPaidAt(), row.getMemberName(), row.getMemberNumber(), row.getTontineName(),
                row.getCycleNo(), row.getAmountXof(), row.getMethod(), row.getStatus(), row.getReceiptNumber())).toList();
        return new CommunityContributionPage(true, rows, result.getTotalElements(), page, size, result.getTotalPages());
    }
}
