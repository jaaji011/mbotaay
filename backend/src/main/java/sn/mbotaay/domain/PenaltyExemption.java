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
import sn.mbotaay.domain.Enums.PenaltyExemptionStatus;

@Entity @Table(name="penalty_exemption") @Getter @NoArgsConstructor
public class PenaltyExemption extends TenantOwned {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @Column(name="penalty_id",nullable=false,updatable=false) private UUID penaltyId;
    @Column(name="amount_xof",nullable=false,updatable=false) private long amountXof;
    @Column(nullable=false,updatable=false) private String reason;
    @Column(name="requested_by",nullable=false,updatable=false) private UUID requestedBy;
    @Column(name="requested_at",nullable=false,updatable=false) private Instant requestedAt=Instant.now();
    @Enumerated(EnumType.STRING) @Column(nullable=false) private PenaltyExemptionStatus status=PenaltyExemptionStatus.PENDING;
    @Column(name="decided_by") private UUID decidedBy;
    @Column(name="decided_at") private Instant decidedAt;
    @Column(name="rejection_note") private String rejectionNote;
    public PenaltyExemption(UUID penaltyId,long amountXof,String reason,UUID requestedBy){this.penaltyId=penaltyId;this.amountXof=amountXof;this.reason=reason;this.requestedBy=requestedBy;}
    public void approve(UUID by){status=PenaltyExemptionStatus.APPROVED;decidedBy=by;decidedAt=Instant.now();}
    public void reject(UUID by,String note){status=PenaltyExemptionStatus.REJECTED;decidedBy=by;decidedAt=Instant.now();rejectionNote=note;}
}
