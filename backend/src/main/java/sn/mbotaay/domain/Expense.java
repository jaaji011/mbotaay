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
import sn.mbotaay.domain.Enums.ExpenseStatus;
import sn.mbotaay.domain.Enums.FundScope;
import sn.mbotaay.domain.Enums.LedgerAccount;

@Entity
@Table(name = "expense")
@Getter @Setter @NoArgsConstructor
public class Expense extends TenantOwned {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Enumerated(EnumType.STRING) @Column(name = "fund_scope", nullable = false, updatable = false) private FundScope fundScope;
    @Enumerated(EnumType.STRING) @Column(name = "account_type", nullable = false, updatable = false) private LedgerAccount accountType = LedgerAccount.CASH;
    @Column(name = "tontine_id", updatable = false) private UUID tontineId;
    @Column(nullable = false, updatable = false) private String category;
    @Column(nullable = false, updatable = false) private String description;
    @Column(name = "amount_xof", nullable = false, updatable = false) private long amountXof;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private ExpenseStatus status = ExpenseStatus.PENDING_VALIDATION;
    @Column(name = "created_by", nullable = false, updatable = false) private UUID createdBy;
    @Column(name = "validated_by") private UUID validatedBy;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();
    @Column(name = "validated_at") private Instant validatedAt;
}
