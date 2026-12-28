package sn.mbotaay.repo;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import sn.mbotaay.domain.Enums.ParticipantStatus;
import sn.mbotaay.domain.TontineParticipant;

public interface ParticipantRepository extends JpaRepository<TontineParticipant, UUID> {
    List<TontineParticipant> findByTontineIdAndStatus(UUID tontineId, ParticipantStatus status);

    List<TontineParticipant> findByTontineId(UUID tontineId);

    @Query("select coalesce(max(p.rotationOrder), 0) from TontineParticipant p where p.tontineId = :tontineId")
    int maxRotationOrder(@Param("tontineId") UUID tontineId);

    boolean existsByTontineIdAndMemberId(UUID tontineId, UUID memberId);

    long countByTontineIdAndStatus(UUID tontineId, ParticipantStatus status);

    void deleteByTontineId(UUID tontineId);

    /** [tontineId, nombre de participants] pour toutes les tontines (évite une requête par ligne de liste). */
    @Query("select p.tontineId, count(p) from TontineParticipant p where p.status = :status group by p.tontineId")
    List<Object[]> countGroupedByTontine(@Param("status") ParticipantStatus status);
}
