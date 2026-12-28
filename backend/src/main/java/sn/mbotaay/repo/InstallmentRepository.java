package sn.mbotaay.repo;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import sn.mbotaay.domain.Enums.InstallmentStatus;
import sn.mbotaay.domain.Installment;

public interface InstallmentRepository extends JpaRepository<Installment, UUID> {

    @Query("select i from Installment i where i.organizationId = :org and i.dueDate >= :start "
            + "and i.dueDate < :end and i.status <> :excluded order by i.dueDate, i.tontineId, i.memberId, i.id")
    org.springframework.data.domain.Page<Installment> currentMonth(@Param("org") UUID org,
            @Param("start") LocalDate start, @Param("end") LocalDate end,
            @Param("excluded") InstallmentStatus excluded, org.springframework.data.domain.Pageable pageable);

    /** Verrou pessimiste : sérialise les paiements concurrents sur une même échéance. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Installment i where i.id = :id")
    Optional<Installment> findByIdForUpdate(@Param("id") UUID id);

    /** Échéances ouvertes d'un membre APRÈS un cycle donné, dans l'ordre des cycles, verrouillées (report d'un trop-perçu). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select i from Installment i
            where i.tontineId = :tontineId and i.memberId = :memberId and i.cycleNo > :cycleNo
              and i.status in :open
            order by i.cycleNo asc
            """)
    List<Installment> findOpenAfterForUpdate(@Param("tontineId") UUID tontineId, @Param("memberId") UUID memberId,
                                             @Param("cycleNo") int cycleNo, @Param("open") Collection<InstallmentStatus> open);

    @Query("select i from Installment i where i.tontineId=:tontineId and i.memberId=:memberId and i.cycleNo>:cycleNo "
            + "and i.status in :open order by i.cycleNo asc")
    List<Installment> findOpenAfter(@Param("tontineId") UUID tontineId,@Param("memberId") UUID memberId,
                                    @Param("cycleNo") int cycleNo,@Param("open") Collection<InstallmentStatus> open);

    /** Verrouille plusieurs échéances dans l'ordre des cycles (même ordre partout : pas d'interblocage). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Installment i where i.id in :ids order by i.cycleNo asc")
    List<Installment> findAllByIdForUpdate(@Param("ids") Collection<UUID> ids);

    /** Échéances ouvertes (non soldées) dont la date est dépassée : candidates à une pénalité de retard. */
    @Query("""
            select i from Installment i
            where i.tontineId = :tontineId and i.status in :open and i.dueDate < :today
            order by i.dueDate asc, i.cycleNo asc
            """)
    List<Installment> findOverdueOpen(@Param("tontineId") UUID tontineId, @Param("open") Collection<InstallmentStatus> open,
                                      @Param("today") LocalDate today);

    List<Installment> findByTontineIdOrderByCycleNoAscDueDateAsc(UUID tontineId);

    List<Installment> findByTontineIdAndDueDateLessThanEqualAndStatusInOrderByDueDateAsc(
            UUID tontineId, LocalDate dueDate, Collection<InstallmentStatus> statuses);

    List<Installment> findByTontineIdAndCycleNo(UUID tontineId, int cycleNo);

    List<Installment> findByMemberIdOrderByDueDateAscCycleNoAsc(UUID memberId);

    boolean existsByMemberIdAndStatusIn(UUID memberId, Collection<InstallmentStatus> statuses);

    long countByTontineId(UUID tontineId);

    @Query("select max(i.dueDate) from Installment i where i.tontineId = :tontineId")
    LocalDate maxDueDate(@Param("tontineId") UUID tontineId);

    /** [tontineId, nombre d'échéances] pour toutes les tontines. */
    @Query("select i.tontineId, count(i) from Installment i group by i.tontineId")
    List<Object[]> countGroupedByTontine();

    /** Échéances qui interdisent la clôture : partiellement payées, ou échues et impayées (une dette ne disparaît pas). */
    @Query("""
            select count(i) from Installment i
            where i.tontineId = :tontineId
              and (i.status = :partial or (i.status = :pending and i.dueDate < :today))
            """)
    long countBlockingClose(@Param("tontineId") UUID tontineId, @Param("partial") InstallmentStatus partial,
                            @Param("pending") InstallmentStatus pending, @Param("today") LocalDate today);

    /** À la clôture : les échéances à venir, non payées, sont annulées (jamais supprimées). */
    @Modifying(flushAutomatically = true)
    @Query("""
            update Installment i set i.status = :cancelled
            where i.tontineId = :tontineId and i.status = :pending and i.dueDate >= :today
            """)
    int cancelUpcoming(@Param("tontineId") UUID tontineId, @Param("cancelled") InstallmentStatus cancelled,
                       @Param("pending") InstallmentStatus pending, @Param("today") LocalDate today);

    @Query("select coalesce(max(i.cycleNo), 0) from Installment i where i.tontineId = :tontineId")
    int maxCycleNo(@Param("tontineId") UUID tontineId);

    @Query("select coalesce(sum(i.amountDueXof), 0L) from Installment i where i.status <> :excluded")
    long sumDue(@Param("excluded") InstallmentStatus excluded);

    @Query("select coalesce(sum(i.amountPaidXof), 0L) from Installment i where i.status <> :excluded")
    long sumPaid(@Param("excluded") InstallmentStatus excluded);

    @Query("select i.tontineId, coalesce(sum(i.amountDueXof),0L), coalesce(sum(i.amountPaidXof),0L), "
            + "coalesce(sum(case when i.dueDate < :today and i.status in :open then i.amountDueXof-i.amountPaidXof else 0L end),0L) "
            + "from Installment i where i.status <> :excluded group by i.tontineId")
    List<Object[]> performanceByTontine(@Param("today") LocalDate today,
            @Param("open") Collection<InstallmentStatus> open, @Param("excluded") InstallmentStatus excluded);

    @Query("""
            select coalesce(sum(i.amountDueXof - i.amountPaidXof), 0L) from Installment i
            where i.status in :open and i.dueDate < :today
            """)
    long sumOverdue(@Param("open") Collection<InstallmentStatus> open, @Param("today") LocalDate today);
}
