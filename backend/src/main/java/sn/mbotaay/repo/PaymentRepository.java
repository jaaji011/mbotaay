package sn.mbotaay.repo;

import java.util.UUID;
import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import sn.mbotaay.domain.Enums.PaymentStatus;
import sn.mbotaay.domain.Payment;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    interface CommunityContributionRow {
        UUID getId();
        Instant getPaidAt();
        String getMemberName();
        String getMemberNumber();
        String getTontineName();
        Integer getCycleNo();
        long getAmountXof();
        sn.mbotaay.domain.Enums.PaymentMethod getMethod();
        PaymentStatus getStatus();
        String getReceiptNumber();
    }

    /** Données minimales pour la vue membre de traçabilité, sans références opérateur ni notes privées. */
    @Query(value = """
            select p.id as id, p.paidAt as paidAt,
                   concat(m.firstName, ' ', m.lastName) as memberName, m.memberNumber as memberNumber,
                   t.name as tontineName, i.cycleNo as cycleNo, p.amountXof as amountXof,
                   p.method as method, p.status as status, p.receiptNumber as receiptNumber
              from Payment p join Member m on m.id = p.memberId
                   join Tontine t on t.id = p.tontineId
                   join Installment i on i.id = p.installmentId
             where p.status <> :excluded
            """,
            countQuery = """
            select count(p) from Payment p
             where p.status <> :excluded
            """)
    Page<CommunityContributionRow> findCommunityContributions(@Param("excluded") PaymentStatus excluded,
                                                               org.springframework.data.domain.Pageable pageable);

    @Query("select p from Payment p where lower(coalesce(p.receiptNumber,'')) like :q "
            + "or lower(coalesce(p.providerRef,'')) like :q order by p.paidAt desc")
    java.util.List<Payment> globalSearch(@Param("q") String query, Pageable pageable);

    @Query(value = "select to_char(date_trunc('month', paid_at at time zone 'Africa/Dakar'), 'YYYY-MM'), "
            + "coalesce(sum(amount_xof),0) from payment where status='CONFIRMED' "
            + "and paid_at >= date_trunc('month', current_date) - interval '5 months' "
            + "group by 1 order by 1", nativeQuery = true)
    java.util.List<Object[]> confirmedByMonthLastSixMonths();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.id=:id")
    java.util.Optional<Payment> findByIdForUpdate(@Param("id") UUID id);

    java.util.List<Payment> findTop500ByStatusOrderByPaidAtAsc(PaymentStatus status);

    java.util.List<Payment> findByMethodAndProviderRefIgnoreCase(sn.mbotaay.domain.Enums.PaymentMethod method,
                                                                  String providerRef);

    /** Tous les paiements d'un membre, du plus récent au plus ancien. */
    java.util.List<Payment> findByMemberIdOrderByPaidAtDesc(UUID memberId);

    java.util.List<Payment> findByTontineIdAndMemberIdInAndStatusAndAllocationRecordedTrueOrderByPaidAtAsc(
            UUID tontineId, java.util.Collection<UUID> memberIds, PaymentStatus status);

    boolean existsByTontineIdAndStatus(UUID tontineId, PaymentStatus status);

    /** Paiements en attente de vérification sur les échéances d'un cycle. */
    @Query("select count(p) from Payment p where p.tontineId = :tontineId and p.status = :status "
            + "and p.installmentId in (select i.id from Installment i where i.tontineId = :tontineId and i.cycleNo = :cycleNo)")
    long countByCycleAndStatus(@Param("tontineId") UUID tontineId, @Param("cycleNo") int cycleNo,
                               @Param("status") PaymentStatus status);
}
