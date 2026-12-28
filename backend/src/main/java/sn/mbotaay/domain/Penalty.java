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
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import sn.mbotaay.domain.Enums.PenaltyStatus;

/**
 * Pénalité de retard d'une échéance (une seule par échéance). Jamais supprimée.
 * PROPOSED (calculée, rafraîchie chaque jour) → APPLIED (validée, montant figé)
 * ou PROPOSED → EXEMPTION_REQUESTED → EXEMPTED (décidée par une autre personne que le demandeur).
 */
@Entity
@Table(name = "penalty")
@Getter
@NoArgsConstructor
public class Penalty extends TenantOwned {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tontine_id", nullable = false, updatable = false)
    private UUID tontineId;

    @Column(name = "member_id", nullable = false, updatable = false)
    private UUID memberId;

    @Column(name = "installment_id", nullable = false, updatable = false)
    private UUID installmentId;

    @Column(name = "amount_xof", nullable = false)
    private long amountXof;

    @Column(name = "late_days", nullable = false)
    private int lateDays;

    @Column(name = "calculated_on", nullable = false)
    private LocalDate calculatedOn;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "rule_snapshot", nullable = false, columnDefinition = "jsonb")
    private PenaltyRule ruleSnapshot;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PenaltyStatus status = PenaltyStatus.PROPOSED;

    @Column(name = "validated_by")
    private UUID validatedBy;

    @Column(name = "validated_at")
    private Instant validatedAt;

    @Column(name = "exemption_reason")
    private String exemptionReason;

    @Column(name = "exemption_requested_by")
    private UUID exemptionRequestedBy;

    @Column(name = "exemption_requested_at")
    private Instant exemptionRequestedAt;

    @Column(name = "exemption_decided_by")
    private UUID exemptionDecidedBy;

    @Column(name = "exemption_decided_at")
    private Instant exemptionDecidedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public Penalty(UUID tontineId, UUID memberId, UUID installmentId, long amountXof, int lateDays, LocalDate calculatedOn,
                   PenaltyRule rule) {
        this.tontineId = tontineId;
        this.memberId = memberId;
        this.installmentId = installmentId;
        this.amountXof = amountXof;
        this.lateDays = lateDays;
        this.calculatedOn = calculatedOn;
        this.ruleSnapshot = rule;
    }

    /** Recalcul quotidien (seulement tant que PROPOSED). */
    public void refresh(long amountXof, int lateDays, LocalDate calculatedOn, PenaltyRule rule) {
        this.amountXof = amountXof;
        this.lateDays = lateDays;
        this.calculatedOn = calculatedOn;
        this.ruleSnapshot = rule;
        this.updatedAt = Instant.now();
    }

    public void validate(UUID by) {
        status = PenaltyStatus.APPLIED;
        validatedBy = by;
        validatedAt = Instant.now();
    }

    public void requestExemption(String reason, UUID by) {
        status = PenaltyStatus.EXEMPTION_REQUESTED;
        exemptionReason = reason;
        exemptionRequestedBy = by;
        exemptionRequestedAt = Instant.now();
    }

    public void approveExemption(UUID by) {
        status = PenaltyStatus.EXEMPTED;
        exemptionDecidedBy = by;
        exemptionDecidedAt = Instant.now();
    }

    /** Demande refusée : la pénalité redevient PROPOSED (le motif et la décision restent dans le journal d'audit). */
    public void rejectExemption() {
        status = PenaltyStatus.PROPOSED;
        exemptionReason = null;
        exemptionRequestedBy = null;
        exemptionRequestedAt = null;
    }
}
