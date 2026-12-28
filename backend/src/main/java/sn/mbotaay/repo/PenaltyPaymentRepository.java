package sn.mbotaay.repo;

import java.util.List;
import java.util.Collection;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import sn.mbotaay.domain.Enums.PaymentStatus;
import sn.mbotaay.domain.PenaltyPayment;

public interface PenaltyPaymentRepository extends JpaRepository<PenaltyPayment, UUID> {
    @Query("select coalesce(sum(p.amountXof),0L) from PenaltyPayment p where p.status = :status")
    long sumByStatus(@Param("status") PaymentStatus status);

    @Query("select coalesce(sum(p.amountXof),0L) from PenaltyPayment p where p.penaltyId=:id and p.status=:status")
    long sumByPenaltyAndStatus(@Param("id") UUID id, @Param("status") PaymentStatus status);
    List<PenaltyPayment> findByPenaltyIdOrderByPaidAtDesc(UUID penaltyId);

    @Query("select p.penaltyId,p.status,sum(p.amountXof) from PenaltyPayment p where p.penaltyId in :ids group by p.penaltyId,p.status")
    List<Object[]> totalsByPenaltyIds(@Param("ids") Collection<UUID> ids);
}
