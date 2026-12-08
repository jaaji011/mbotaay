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
import org.hibernate.annotations.Immutable;
import sn.mbotaay.domain.Enums.Direction;
import sn.mbotaay.domain.Enums.EntryType;
import sn.mbotaay.domain.Enums.FundScope;
import sn.mbotaay.domain.Enums.LedgerAccount;
import sn.mbotaay.domain.Enums.PaymentMethod;

/**
 * Écriture du grand livre. IMMUABLE : jamais modifiée ni supprimée (droits SQL + trigger + @Immutable).
 * Une correction passe par une nouvelle écriture de contrepassation (entryType = REVERSAL, reversalOf = original).
 */
@Entity
@Table(name = "ledger_entry")
@Immutable
@Getter
@NoArgsConstructor
public class LedgerEntry extends TenantOwned {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tontine_id")
    private UUID tontineId;

    @Enumerated(EnumType.STRING)
    @Column(name = "fund_scope", nullable = false)
    private FundScope fundScope = FundScope.TONTINE;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", nullable = false)
    private LedgerAccount accountType = LedgerAccount.CASH;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false)
    private EntryType entryType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Direction direction;

    @Column(name = "amount_xof", nullable = false)
    private long amountXof;

    @Column(name = "payment_id")
    private UUID paymentId;

    @Column(name = "payout_id")
    private UUID payoutId;

    @Column(name = "penalty_payment_id")
    private UUID penaltyPaymentId;

    @Column(name = "expense_id")
    private UUID expenseId;

    @Column(name = "loan_contract_id")
    private UUID loanContractId;

    @Column(name = "loan_repayment_id")
    private UUID loanRepaymentId;

    @Column(name = "member_id")
    private UUID memberId;

    @Column(name = "reversal_of")
    private UUID reversalOf;

    @Column(nullable = false)
    private String reference;

    private String description;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public static LedgerEntry forTontine(UUID tontineId, EntryType type, Direction direction, long amountXof,
                                         UUID paymentId, UUID memberId, UUID reversalOf,
                                         String reference, String description, UUID createdBy) {
        LedgerEntry e = new LedgerEntry();
        e.tontineId = tontineId;
        e.fundScope = FundScope.TONTINE;
        e.entryType = type;
        e.direction = direction;
        e.amountXof = amountXof;
        e.paymentId = paymentId;
        e.memberId = memberId;
        e.reversalOf = reversalOf;
        e.reference = reference;
        e.description = description;
        e.createdBy = createdBy;
        return e;
    }

    /** Écriture liée à une distribution (versement au bénéficiaire, ou sa contrepassation). */
    public static LedgerEntry forPayout(UUID tontineId, EntryType type, Direction direction, long amountXof,
                                        UUID payoutId, UUID memberId, UUID reversalOf, LedgerAccount accountType,
                                        String reference, String description, UUID createdBy) {
        LedgerEntry e = forTontine(tontineId, type, direction, amountXof, null, memberId, reversalOf,
                reference, description, createdBy);
        e.payoutId = payoutId;
        e.accountType = accountType;
        return e;
    }

    public static LedgerEntry forPayment(UUID tontineId, EntryType type, Direction direction, long amountXof,
                                         PaymentMethod method, UUID paymentId, UUID memberId, UUID reversalOf,
                                         String reference, String description, UUID createdBy) {
        LedgerEntry e = forTontine(tontineId,type,direction,amountXof,paymentId,memberId,reversalOf,reference,description,createdBy);
        e.accountType = accountFor(method);
        return e;
    }

    public static LedgerEntry forPenalty(UUID tontineId, EntryType type, Direction direction, long amountXof,
                                         LedgerAccount accountType,
                                         UUID penaltyPaymentId, UUID memberId, UUID reversalOf,
                                         String reference, String description, UUID createdBy) {
        LedgerEntry e = forTontine(tontineId, type, direction, amountXof, null, memberId, reversalOf,
                reference, description, createdBy);
        e.penaltyPaymentId = penaltyPaymentId;
        e.accountType = accountType;
        return e;
    }

    public static LedgerEntry forExpense(FundScope scope, LedgerAccount accountType, UUID tontineId, EntryType type, Direction direction,
                                         long amountXof, UUID expenseId, UUID reversalOf,
                                         String reference, String description, UUID createdBy) {
        LedgerEntry e = forTontine(tontineId, type, direction, amountXof, null, null, reversalOf,
                reference, description, createdBy);
        e.fundScope = scope;
        e.accountType = accountType;
        e.expenseId = expenseId;
        return e;
    }

    public static LedgerEntry forLoan(FundScope scope, LedgerAccount accountType, UUID tontineId, EntryType type, Direction direction,
                                      long amountXof, UUID loanId, UUID memberId, UUID repaymentId, UUID reversalOf,
                                      String reference, String description, UUID createdBy) {
        LedgerEntry e = forTontine(tontineId,type,direction,amountXof,null,memberId,reversalOf,reference,description,createdBy);
        e.fundScope=scope; e.accountType=accountType; e.loanContractId=loanId; e.loanRepaymentId=repaymentId;
        return e;
    }

    private static LedgerAccount accountFor(PaymentMethod method) {
        return method == PaymentMethod.CASH ? LedgerAccount.CASH : LedgerAccount.MOBILE_MONEY;
    }
}
