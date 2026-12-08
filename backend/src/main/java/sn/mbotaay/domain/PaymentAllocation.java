package sn.mbotaay.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Part d'un paiement affectée à une échéance (append-only : jamais modifiée ni supprimée). */
@Entity
@Table(name = "payment_allocation")
@Getter
@NoArgsConstructor
public class PaymentAllocation extends TenantOwned {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "payment_id", nullable = false, updatable = false)
    private UUID paymentId;

    @Column(name = "installment_id", nullable = false, updatable = false)
    private UUID installmentId;

    @Column(name = "amount_xof", nullable = false, updatable = false)
    private long amountXof;

    public PaymentAllocation(UUID paymentId, UUID installmentId, long amountXof) {
        this.paymentId = paymentId;
        this.installmentId = installmentId;
        this.amountXof = amountXof;
    }
}
