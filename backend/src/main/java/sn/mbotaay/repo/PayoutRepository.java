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
import sn.mbotaay.domain.Enums.PayoutStatus;
import sn.mbotaay.domain.Payout;

public interface PayoutRepository extends JpaRepository<Payout, UUID> {

    List<Payout> findByTontineIdOrderByCycleNoAscCreatedAtAsc(UUID tontineId);

    /** Les tours d'un membre en tant que bénéficiaire. */
    List<Payout> findByBeneficiaryMemberIdOrderByCycleNoAsc(UUID beneficiaryMemberId);

    @Query("select p from Payout p where p.id = :id")
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Payout> findByIdForUpdate(@Param("id") UUID id);

    boolean existsByTontineIdAndStatusNot(UUID tontineId, PayoutStatus status);

    boolean existsByTontineIdAndStatus(UUID tontineId, PayoutStatus status);

    @Query("select p.cycleNo from Payout p where p.tontineId = :tontineId and p.status <> :excluded")
    List<Integer> activeCycles(@Param("tontineId") UUID tontineId, @Param("excluded") PayoutStatus excluded);

    /** Annule en bloc les distributions pas encore versées (clôture de la tontine). */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @Query("update Payout p set p.status = :cancelled where p.tontineId = :tontineId and p.status in :open")
    int cancelOpen(@Param("tontineId") UUID tontineId, @Param("cancelled") PayoutStatus cancelled,
                   @Param("open") Collection<PayoutStatus> open);
}
