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
import sn.mbotaay.domain.Enums.PaymentMethod;
import sn.mbotaay.domain.Enums.PaymentStatus;

@Entity
@Table(name = "penalty_payment")
@Getter @Setter @NoArgsConstructor
public class PenaltyPayment extends TenantOwned {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(name = "penalty_id", nullable = false, updatable = false) private UUID penaltyId;
    @Column(name = "amount_xof", nullable = false, updatable = false) private long amountXof;
    @Enumerated(EnumType.STRING) @Column(nullable = false, updatable = false) private PaymentMethod method;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private PaymentStatus status;
    @Column(name = "provider_ref") private String providerRef;
    @Column(name = "receipt_number") private String receiptNumber;
    @Column(name = "recorded_by", nullable = false, updatable = false) private UUID recordedBy;
    @Column(name = "paid_at", nullable = false, updatable = false) private Instant paidAt = Instant.now();
    @Column(name = "confirmed_by") private UUID confirmedBy;
    @Column(name = "confirmed_at") private Instant confirmedAt;
}
