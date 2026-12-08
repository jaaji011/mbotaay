package sn.mbotaay.tenant;

import java.util.UUID;

/**
 * Contexte du tenant de la requête courante (lié au thread).
 * Alimenté UNIQUEMENT à partir du JWT vérifié (ou par du code serveur de confiance), jamais par le client.
 */
public final class TenantContext {

    private record Ctx(UUID tenantId, boolean platformAdmin) {}

    private static final ThreadLocal<Ctx> CURRENT = new ThreadLocal<>();

    private TenantContext() {}

    public static void set(UUID tenantId, boolean platformAdmin) {
        CURRENT.set(new Ctx(tenantId, platformAdmin));
    }

    public static UUID tenantId() {
        Ctx c = CURRENT.get();
        return c == null ? null : c.tenantId();
    }

    public static boolean isPlatformAdmin() {
        Ctx c = CURRENT.get();
        return c != null && c.platformAdmin();
    }

    /** Tenant obligatoire : lève une erreur si aucun tenant n'est défini (échec sûr). */
    public static UUID requireTenantId() {
        UUID id = tenantId();
        if (id == null) {
            throw new IllegalStateException("Aucun tenant dans le contexte courant");
        }
        return id;
    }

    public static void clear() {
        CURRENT.remove();
    }
}
