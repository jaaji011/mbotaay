package sn.mbotaay.security;

import java.util.UUID;

/** Identité authentifiée, issue du JWT vérifié. organizationId est null pour le propriétaire de la plateforme. */
public record AuthPrincipal(UUID userId, UUID organizationId, Role role) {}
