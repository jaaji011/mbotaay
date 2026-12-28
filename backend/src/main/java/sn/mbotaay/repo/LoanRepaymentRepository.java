package sn.mbotaay.repo;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import sn.mbotaay.domain.Enums.RepaymentStatus;
import sn.mbotaay.domain.LoanRepayment;

public interface LoanRepaymentRepository extends JpaRepository<LoanRepayment,UUID> {
    @Query("select coalesce(sum(r.amountXof),0L) from LoanRepayment r where r.loanId=:loanId and r.status=:status")
    long sumByLoanAndStatus(@Param("loanId") UUID loanId,@Param("status") RepaymentStatus status);
    List<LoanRepayment> findByLoanIdOrderByCreatedAtDesc(UUID loanId);
    @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select r from LoanRepayment r where r.id=:id")
    Optional<LoanRepayment> findByIdForUpdate(@Param("id") UUID id);
}
