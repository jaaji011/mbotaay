package sn.mbotaay.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import sn.mbotaay.domain.Enums.ConfirmationSource;
import sn.mbotaay.domain.Enums.PaymentMethod;
import sn.mbotaay.domain.Enums.PaymentStatus;

@Entity
@Table(name = "payment")
@Getter
@Setter
@NoArgsConstructor
public class Payment extends TenantOwned {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tontine_id", nullable = false, updatable = false)
    private UUID tontineId;

    @Column(name = "member_id", nullable = false, updatable = false)
    private UUID memberId;

    @Column(name = "installment_id", nullable = false, updatable = false)
    private UUID installmentId;

    @Column(name = "amount_xof", nullable = false, updatable = false)
    private long amountXof;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private PaymentMethod method;

    @Enumerated(EnumType.STRING)
    @Column(name = "confirmation_source", nullable = false)
    private ConfirmationSource confirmationSource;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus status;

    @Column(name = "provider_ref")
    private String providerRef;

    @Column(name = "receipt_number")
    private String receiptNumber;

    private String note;

    @Column(name = "paid_at", nullable = false, updatable = false)
    private Instant paidAt = Instant.now();

    @Column(name = "recorded_by", nullable = false, updatable = false)
    private UUID recordedBy;

    /** Distingue une avance récente sans allocation (crédit intégral) d'un ancien paiement sans trace de répartition. */
    @Column(name = "allocation_recorded", nullable = false)
    private boolean allocationRecorded;
}
