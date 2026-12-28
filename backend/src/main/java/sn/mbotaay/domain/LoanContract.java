package sn.mbotaay.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import sn.mbotaay.domain.Enums.FundScope;
import sn.mbotaay.domain.Enums.LoanStatus;
import sn.mbotaay.domain.Enums.LoanType;
import sn.mbotaay.domain.Enums.LedgerAccount;

@Entity @Table(name="loan_contract") @Getter @Setter @NoArgsConstructor
public class LoanContract extends TenantOwned {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @Enumerated(EnumType.STRING) @Column(name="loan_type",nullable=false,updatable=false) private LoanType loanType;
    @Enumerated(EnumType.STRING) @Column(name="fund_scope",nullable=false,updatable=false) private FundScope fundScope;
    @Enumerated(EnumType.STRING) @Column(name="account_type",nullable=false,updatable=false) private LedgerAccount accountType=LedgerAccount.CASH;
    @Column(name="tontine_id",updatable=false) private UUID tontineId;
    @Column(name="member_id",updatable=false) private UUID memberId;
    @Column(name="counterparty_name",updatable=false) private String counterpartyName;
    @Column(name="principal_xof",nullable=false,updatable=false) private long principalXof;
    @Column(nullable=false,updatable=false) private String purpose;
    @Column(name="due_date",updatable=false) private LocalDate dueDate;
    @Enumerated(EnumType.STRING) @Column(nullable=false) private LoanStatus status=LoanStatus.PENDING_VALIDATION;
    @Column(name="created_by",nullable=false,updatable=false) private UUID createdBy;
    @Column(name="validated_by") private UUID validatedBy;
    @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt=Instant.now();
    @Column(name="validated_at") private Instant validatedAt;
}
