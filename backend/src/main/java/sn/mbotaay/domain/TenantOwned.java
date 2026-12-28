package sn.mbotaay.domain;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import java.util.UUID;
import sn.mbotaay.tenant.TenantContext;

/**
 * Base de toutes les entités appartenant à une association.
 * L'organization_id est fixé par le serveur à partir du contexte authentifié :
 * il ne vient jamais d'une donnée envoyée par le client.
 */
@MappedSuperclass
public abstract class TenantOwned {

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @PrePersist
    void assignTenant() {
        if (organizationId == null) {
            organizationId = TenantContext.requireTenantId();
        }
    }

    public UUID getOrganizationId() {
        return organizationId;
    }
}
