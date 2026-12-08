package sn.mbotaay.repo;

import java.util.Optional;
import java.util.UUID;
import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import sn.mbotaay.domain.Enums.Direction;
import sn.mbotaay.domain.Enums.EntryType;
import sn.mbotaay.domain.Enums.FundScope;
import sn.mbotaay.domain.Enums.LedgerAccount;
import sn.mbotaay.domain.LedgerEntry;

public interface LedgerRepository extends JpaRepository<LedgerEntry, UUID>, JpaSpecificationExecutor<LedgerEntry> {

    @Query("select l from LedgerEntry l where lower(l.reference) like :q or lower(coalesce(l.description,'')) like :q order by l.createdAt desc")
    java.util.List<LedgerEntry> globalSearch(@Param("q") String query, Pageable pageable);

    Optional<LedgerEntry> findFirstByPaymentIdAndEntryType(UUID paymentId, EntryType entryType);

    Optional<LedgerEntry> findFirstByPayoutIdAndEntryType(UUID payoutId, EntryType entryType);

    Optional<LedgerEntry> findFirstByPenaltyPaymentIdAndEntryType(UUID penaltyPaymentId, EntryType entryType);

    Optional<LedgerEntry> findFirstByExpenseIdAndEntryType(UUID expenseId, EntryType entryType);

    Optional<LedgerEntry> findFirstByLoanContractIdAndEntryType(UUID loanId, EntryType entryType);

    Optional<LedgerEntry> findFirstByLoanRepaymentIdAndEntryType(UUID repaymentId, EntryType entryType);

    /** Total d'un sens (IN/OUT) pour UNE tontine : les fonds ne sont jamais mélangés. */
    @Query("select coalesce(sum(l.amountXof), 0L) from LedgerEntry l "
            + "where l.tontineId = :tontineId and l.direction = :direction")
    long sumByTontine(@Param("tontineId") UUID tontineId, @Param("direction") Direction direction);

    /** Total d'un sens pour toute l'association (filtré par la RLS). */
    @Query("select coalesce(sum(l.amountXof), 0L) from LedgerEntry l where l.direction = :direction")
    long sumAll(@Param("direction") Direction direction);

    @Query("select coalesce(sum(l.amountXof),0L) from LedgerEntry l where l.fundScope=:scope and l.direction=:direction")
    long sumByScope(@Param("scope") FundScope scope, @Param("direction") Direction direction);

    @Query("select coalesce(sum(l.amountXof),0L) from LedgerEntry l where l.accountType=:account and l.direction=:direction")
    long sumByAccount(@Param("account") LedgerAccount account,@Param("direction") Direction direction);

    @Query("select coalesce(sum(l.amountXof),0L) from LedgerEntry l where l.fundScope=:scope and l.accountType=:account and l.direction=:direction")
    long sumByScopeAndAccount(@Param("scope") FundScope scope,@Param("account") LedgerAccount account,@Param("direction") Direction direction);

    @Query("select coalesce(sum(l.amountXof),0L) from LedgerEntry l where l.tontineId=:tontineId and l.accountType=:account and l.direction=:direction")
    long sumByTontineAndAccount(@Param("tontineId") UUID tontineId,@Param("account") LedgerAccount account,@Param("direction") Direction direction);
}
