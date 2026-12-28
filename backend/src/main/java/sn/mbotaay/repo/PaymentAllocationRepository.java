package sn.mbotaay.repo;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import sn.mbotaay.domain.PaymentAllocation;

public interface PaymentAllocationRepository extends JpaRepository<PaymentAllocation, UUID> {

    @org.springframework.data.jpa.repository.Query(value = "select * from effective_payment_allocation where payment_id = :id", nativeQuery = true)
    List<PaymentAllocation> findByPaymentId(@org.springframework.data.repository.query.Param("id") UUID paymentId);

    @org.springframework.data.jpa.repository.Query(value = "select * from effective_payment_allocation where payment_id in (:ids)", nativeQuery = true)
    List<PaymentAllocation> findByPaymentIdIn(@org.springframework.data.repository.query.Param("ids") Collection<UUID> paymentIds);

    @org.springframework.data.jpa.repository.Query("select coalesce(sum(a.amountXof),0L) from PaymentAllocation a where a.paymentId=:paymentId")
    long sumByPaymentId(@org.springframework.data.repository.query.Param("paymentId") UUID paymentId);
}
