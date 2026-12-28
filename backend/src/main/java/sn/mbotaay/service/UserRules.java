package sn.mbotaay.service;

import java.security.SecureRandom;
import java.util.EnumSet;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import sn.mbotaay.security.Role;
import sn.mbotaay.service.Exceptions.BusinessRuleException;

/** Règles pures de la gestion des utilisateurs (sans accès base, testables seules). */
public final class UserRules {

    /** Rôles qu'un administrateur peut attribuer. Pas d'administrateur supplémentaire, pas de rôle plateforme. */
    public static final Set<Role> ASSIGNABLE = EnumSet.of(Role.PRESIDENT, Role.TREASURER, Role.SECRETARY, Role.COLLECTOR);

    /** Comptes que l'administrateur peut désactiver, réinitialiser ou déconnecter : l'équipe et les comptes membre. */
    public static final Set<Role> MANAGEABLE = EnumSet.of(Role.PRESIDENT, Role.TREASURER, Role.SECRETARY, Role.COLLECTOR, Role.MEMBER);

    private static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";   // sans 0/O, 1/l/I
    private static final SecureRandom RANDOM = new SecureRandom();
    public static final int MIN_PASSWORD_LENGTH = 10;

    private UserRules() {}

    public static void requireAssignable(Role role) {
        if (role == null || !ASSIGNABLE.contains(role)) {
            throw new BusinessRuleException("Ce rôle ne peut pas être attribué : choisissez présidente, trésorière, secrétaire ou collecteur.");
        }
    }

    /** Un administrateur ne modifie ni son propre compte (risque de verrouillage) ni un autre administrateur. */
    public static void requireManageable(UUID target, Role targetRole, UUID actor) {
        if (target.equals(actor)) {
            throw new BusinessRuleException("Vous ne pouvez pas modifier votre propre compte ici : utilisez « Changer mon mot de passe ».");
        }
        if (!MANAGEABLE.contains(targetRole)) {
            throw new BusinessRuleException("Ce compte ne peut pas être modifié depuis cet écran.");
        }
    }

    /** Le rôle d'un compte membre ne change pas : il reste lié à sa fiche et à son espace personnel. */
    public static void requireRoleChangeable(Role current) {
        if (current == Role.MEMBER) {
            throw new BusinessRuleException("Le compte d'un membre garde son rôle : désactivez-le plutôt.");
        }
    }

    public static void validateNewPassword(String current, String candidate) {
        if (candidate == null || candidate.length() < MIN_PASSWORD_LENGTH) {
            throw new BusinessRuleException("Le nouveau mot de passe doit contenir au moins " + MIN_PASSWORD_LENGTH + " caractères.");
        }
        if (candidate.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new BusinessRuleException("Le mot de passe ne doit pas dépasser 72 octets UTF-8.");
        }        if (candidate.equals(current)) {
            throw new BusinessRuleException("Le nouveau mot de passe doit être différent de l'ancien.");
        }
    }

    public static String temporaryPassword() {
        return temporaryPassword(RANDOM);
    }

    /** 12 caractères lisibles, groupés par 4 (ex. « k7Tq-Xm3Z-9bRd »), sans caractères ambigus. */
    public static String temporaryPassword(Random random) {
        StringBuilder sb = new StringBuilder(14);
        for (int i = 0; i < 12; i++) {
            if (i > 0 && i % 4 == 0) {
                sb.append('-');
            }
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }
}
