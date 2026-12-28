package sn.mbotaay.service;

import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.AuditLog;
import sn.mbotaay.repo.AuditLogRepository;
import sn.mbotaay.security.AuthPrincipal;

/** Écrit dans le journal d'audit DANS la transaction de l'action : pas d'action sans trace. */
@Service
public class AuditService {

    private final AuditLogRepository repo;

    public AuditService(AuditLogRepository repo) {
        this.repo = repo;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void log(AuthPrincipal actor, String action, String entityType, UUID entityId, Map<String, Object> details) {
        repo.save(new AuditLog(actor.userId(), action, entityType, entityId, details));
    }
}
