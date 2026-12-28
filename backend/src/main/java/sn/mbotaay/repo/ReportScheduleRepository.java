package sn.mbotaay.repo;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import sn.mbotaay.domain.ReportSchedule;

public interface ReportScheduleRepository extends JpaRepository<ReportSchedule, UUID> {
    Optional<ReportSchedule> findByUserId(UUID userId);
    List<ReportSchedule> findByEnabledTrueAndNextRunAtLessThanEqualOrderByNextRunAtAsc(Instant due);
}
