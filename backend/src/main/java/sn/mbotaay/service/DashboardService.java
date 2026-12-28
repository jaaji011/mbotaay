package sn.mbotaay.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.Enums.Direction;
import sn.mbotaay.domain.Enums.InstallmentStatus;
import sn.mbotaay.domain.Enums.MemberStatus;
import sn.mbotaay.domain.Enums.PaymentStatus;
import sn.mbotaay.domain.Enums.TontineStatus;
import sn.mbotaay.repo.InstallmentRepository;
import sn.mbotaay.repo.LedgerRepository;
import sn.mbotaay.repo.MemberRepository;
import sn.mbotaay.repo.PenaltyRepository;
import sn.mbotaay.repo.PenaltyPaymentRepository;
import sn.mbotaay.repo.PenaltyExemptionRepository;
import sn.mbotaay.domain.Enums.PenaltyExemptionStatus;
import sn.mbotaay.repo.TontineRepository;
import sn.mbotaay.repo.PaymentRepository;
import sn.mbotaay.domain.Tontine;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import sn.mbotaay.web.Dtos.DashboardMonth;
import sn.mbotaay.web.Dtos.TontinePerformance;
import sn.mbotaay.web.Dtos.DashboardSummary;

@Service
public class DashboardService {

    private static final ZoneId DAKAR = ZoneId.of("Africa/Dakar");

    private final MemberRepository members;
    private final TontineRepository tontines;
    private final InstallmentRepository installments;
    private final LedgerRepository ledger;
    private final PenaltyRepository penalties;
    private final PenaltyPaymentRepository penaltyPayments;
    private final PenaltyExemptionRepository penaltyExemptions;
    private final PaymentRepository payments;

    public DashboardService(MemberRepository members, TontineRepository tontines,
                            InstallmentRepository installments, LedgerRepository ledger,
                            PenaltyRepository penalties, PenaltyPaymentRepository penaltyPayments,PenaltyExemptionRepository penaltyExemptions,
                            PaymentRepository payments) {
        this.members = members;
        this.tontines = tontines;
        this.installments = installments;
        this.ledger = ledger;
        this.penalties = penalties;
        this.penaltyPayments = penaltyPayments;
        this.penaltyExemptions=penaltyExemptions;
        this.payments = payments;
    }

    @Transactional(readOnly = true)
    public DashboardSummary summary() {
        long active = members.countByStatus(MemberStatus.ACTIVE);
        long total = members.count();
        long overdue = installments.sumOverdue(
                List.of(InstallmentStatus.PENDING, InstallmentStatus.PARTIAL), LocalDate.now(DAKAR));
        long in = ledger.sumAll(Direction.IN);
        long out = ledger.sumAll(Direction.OUT);
        long penaltiesAssessed = Math.max(0,penalties.sumAppliedAmount()-penaltyExemptions.sumByStatus(PenaltyExemptionStatus.APPROVED));
        long penaltiesCollected = penaltyPayments.sumByStatus(PaymentStatus.CONFIRMED);
        return new DashboardSummary(
                total,
                active,
                tontines.countByStatus(TontineStatus.ACTIVE),
                tontines.count(),
                installments.sumDue(InstallmentStatus.CANCELLED),
                installments.sumPaid(InstallmentStatus.CANCELLED),
                overdue,
                in,
                out,
                in - out,
                penaltiesAssessed,
                penaltiesCollected,
                Math.max(0, penaltiesAssessed - penaltiesCollected),
                payments.confirmedByMonthLastSixMonths().stream()
                        .map(row -> new DashboardMonth((String) row[0], ((Number) row[1]).longValue())).toList(),
                performance());
    }

    private List<TontinePerformance> performance() {
        Map<UUID, String> names = tontines.findAll().stream().collect(Collectors.toMap(Tontine::getId, Tontine::getName));
        return installments.performanceByTontine(LocalDate.now(DAKAR),
                        List.of(InstallmentStatus.PENDING, InstallmentStatus.PARTIAL), InstallmentStatus.CANCELLED)
                .stream().map(row -> new TontinePerformance((UUID) row[0], names.getOrDefault((UUID) row[0], "Tontine"),
                        ((Number) row[1]).longValue(), ((Number) row[2]).longValue(), ((Number) row[3]).longValue()))
                .sorted((a, b) -> Long.compare(b.expectedXof(), a.expectedXof())).limit(8).toList();
    }
}
