package sn.mbotaay.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import sn.mbotaay.domain.Enums.RepaymentStatus;

@Entity @Table(name="loan_repayment") @Getter @Setter @NoArgsConstructor
public class LoanRepayment extends TenantOwned {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @Column(name="loan_id",nullable=false,updatable=false) private UUID loanId;
    @Column(name="amount_xof",nullable=false,updatable=false) private long amountXof;
    @Enumerated(EnumType.STRING) @Column(nullable=false) private RepaymentStatus status=RepaymentStatus.PENDING_VALIDATION;
    @Column(name="created_by",nullable=false,updatable=false) private UUID createdBy;
    @Column(name="validated_by") private UUID validatedBy;
    @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt=Instant.now();
    @Column(name="validated_at") private Instant validatedAt;
}
