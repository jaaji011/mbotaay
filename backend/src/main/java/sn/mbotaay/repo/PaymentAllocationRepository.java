package sn.mbotaay.repo;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import sn.mbotaay.domain.PaymentAllocation;

public interface PaymentAllocationRepository extends JpaRepository<PaymentAllocation, UUID> {

    List<PaymentAllocation> findByPaymentId(UUID paymentId);

    List<PaymentAllocation> findByPaymentIdIn(Collection<UUID> paymentIds);

    @org.springframework.data.jpa.repository.Query("select coalesce(sum(a.amountXof),0L) from PaymentAllocation a where a.paymentId=:paymentId")
    long sumByPaymentId(@org.springframework.data.repository.query.Param("paymentId") UUID paymentId);
}
