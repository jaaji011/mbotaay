package sn.mbotaay.service;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.security.Role;

/**
 * Accès aux jetons à usage unique, uniquement via les fonctions SQL (la table est fermée au rôle applicatif).
 * Les appels rejoignent la transaction en cours : un compte tout juste créé est donc visible.
 */
@Component
public class TokenStore {

    /** Compte dont le mot de passe vient d'être défini par un lien. */
    public record ConsumedUser(UUID userId, UUID organizationId, Role role, String fullName) {}

    private final EntityManager em;

    public TokenStore(EntityManager em) {
        this.em = em;
    }

    @Transactional
    public boolean invalidatePendingInvitation(UUID userId, UUID organizationId) {
        return Boolean.TRUE.equals(em.createNativeQuery("select auth_invalidate_pending_invitation(:u, :o)")
                .setParameter("u", userId).setParameter("o", organizationId).getSingleResult());
    }

    /** false si le compte n'est pas actif ou si un jeton a été émis il y a moins d'une minute. */
    @Transactional
    public boolean issue(UUID userId, String tokenHash, String purpose, int ttlMinutes) {
        Object r = em.createNativeQuery("select auth_issue_token(:u, :h, :p, :t)")
                .setParameter("u", userId).setParameter("h", tokenHash)
                .setParameter("p", purpose).setParameter("t", ttlMinutes)
                .getSingleResult();
        return Boolean.TRUE.equals(r);
    }

    /** Consomme le jeton ET enregistre le nouveau mot de passe (haché) en une opération atomique. */
    @Transactional
    @SuppressWarnings("unchecked")
    public Optional<ConsumedUser> consume(String tokenHash, String passwordHash) {
        List<Object[]> rows = em.createNativeQuery("select user_id, organization_id, role, full_name from auth_consume_token(:h, :p)")
                .setParameter("h", tokenHash).setParameter("p", passwordHash)
                .getResultList();
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        Object[] r = rows.get(0);
        return Optional.of(new ConsumedUser((UUID) r[0], (UUID) r[1], Role.valueOf((String) r[2]), (String) r[3]));
    }
}
