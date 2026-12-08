package sn.mbotaay.repo;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import sn.mbotaay.domain.AuditLog;

public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {}
