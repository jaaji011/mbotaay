package sn.mbotaay.repo;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import sn.mbotaay.domain.Enums.PenaltyExemptionStatus;
import sn.mbotaay.domain.PenaltyExemption;

public interface PenaltyExemptionRepository extends JpaRepository<PenaltyExemption,UUID> {
    List<PenaltyExemption> findByPenaltyIdOrderByRequestedAtDesc(UUID penaltyId);
    List<PenaltyExemption> findByPenaltyIdIn(Collection<UUID> penaltyIds);
    boolean existsByPenaltyIdAndStatus(UUID penaltyId,PenaltyExemptionStatus status);
    @Query("select coalesce(sum(e.amountXof),0L) from PenaltyExemption e where e.penaltyId=:id and e.status=:status")
    long sumByPenaltyAndStatus(@Param("id") UUID id,@Param("status") PenaltyExemptionStatus status);
    @Query("select coalesce(sum(e.amountXof),0L) from PenaltyExemption e where e.status=:status")
    long sumByStatus(@Param("status") PenaltyExemptionStatus status);
    @Query("select e.penaltyId,e.status,sum(e.amountXof) from PenaltyExemption e where e.penaltyId in :ids group by e.penaltyId,e.status")
    List<Object[]> totalsByPenaltyIds(@Param("ids") Collection<UUID> ids);
    @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select e from PenaltyExemption e where e.id=:id")
    Optional<PenaltyExemption> findByIdForUpdate(@Param("id") UUID id);
}
