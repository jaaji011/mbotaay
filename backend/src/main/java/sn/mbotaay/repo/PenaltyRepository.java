package sn.mbotaay.repo;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import sn.mbotaay.domain.Enums.PenaltyStatus;
import sn.mbotaay.domain.Penalty;

public interface PenaltyRepository extends JpaRepository<Penalty, UUID> {

    @Query("select coalesce(sum(p.amountXof),0L) from Penalty p where p.status = sn.mbotaay.domain.Enums.PenaltyStatus.APPLIED")
    long sumAppliedAmount();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Penalty p where p.id = :id")
    Optional<Penalty> findByIdForUpdate(@Param("id") UUID id);

    List<Penalty> findByInstallmentIdIn(Collection<UUID> installmentIds);

    List<Penalty> findTop500ByOrderByUpdatedAtDesc();

    List<Penalty> findTop500ByStatusOrderByUpdatedAtDesc(PenaltyStatus status);

    List<Penalty> findByMemberIdAndStatusOrderByCreatedAtDesc(UUID memberId, PenaltyStatus status);
}
