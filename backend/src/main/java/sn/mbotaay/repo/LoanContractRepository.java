package sn.mbotaay.repo;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import sn.mbotaay.domain.LoanContract;
import sn.mbotaay.domain.Enums.LoanStatus;

public interface LoanContractRepository extends JpaRepository<LoanContract,UUID> {
    List<LoanContract> findTop500ByOrderByCreatedAtDesc();
    boolean existsByTontineIdAndStatusIn(UUID tontineId,java.util.Collection<LoanStatus> statuses);
    @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select l from LoanContract l where l.id=:id")
    Optional<LoanContract> findByIdForUpdate(@Param("id") UUID id);
}
