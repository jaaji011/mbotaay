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
import sn.mbotaay.domain.Enums.PayoutStatus;

/**
 * Distribution du « pot » d'un cycle à son bénéficiaire.
 * Cycle de vie : PLANNED → PENDING_VALIDATION → VALIDATED → PAID (ou CANCELLED).
 * Contrôle « quatre yeux » : validatedBy ≠ createdBy (service + contrainte SQL).
 * Jamais supprimée : on annule ou on contrepasse.
 */
@Entity
@Table(name = "payout")
@Getter
@Setter
@NoArgsConstructor
public class Payout extends TenantOwned {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tontine_id", nullable = false, updatable = false)
    private UUID tontineId;

    @Column(name = "cycle_no", nullable = false, updatable = false)
    private int cycleNo;

    @Column(name = "beneficiary_member_id", nullable = false, updatable = false)
    private UUID beneficiaryMemberId;

    @Column(name = "expected_xof", nullable = false)
    private long expectedXof;

    @Column(name = "distributed_xof")
    private Long distributedXof;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PayoutStatus status = PayoutStatus.PLANNED;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "validated_by")
    private UUID validatedBy;

    @Column(name = "distributed_at")
    private Instant distributedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();
}
