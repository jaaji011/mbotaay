package sn.mbotaay.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import sn.mbotaay.domain.Enums.UserStatus;
import sn.mbotaay.security.Role;

@Entity
@Table(name = "app_user")
@Getter
@Setter
@NoArgsConstructor
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** null uniquement pour le propriétaire de la plateforme. */
    @Column(name = "organization_id", updatable = false)
    private UUID organizationId;

    @Column(nullable = false)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    /** Sexe facultatif déclaré par le titulaire du compte, pour accorder les intitulés de rôle. */
    @Column(name = "sex")
    private String sex;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UserStatus status = UserStatus.ACTIVE;

    /** Vrai tant que l'utilisateur utilise le mot de passe provisoire remis par l'administrateur. */
    @Column(name = "must_change_password", nullable = false)
    private boolean mustChangePassword;

    /** Incrémenter invalide immédiatement tous les jetons déjà émis (déconnexion de toutes les sessions). */
    @Column(name = "token_version", nullable = false)
    private int tokenVersion;

    /** Invité par e-mail, n'a pas encore choisi son mot de passe. */
    @Column(name = "invitation_pending", nullable = false)
    private boolean invitationPending;

    /** Secret TOTP CHIFFRÉ (AES-GCM) ; jamais exposé. Présent dès le début de l'activation, utilisé seulement si totpEnabled. */
    @Column(name = "totp_secret_enc")
    private String totpSecretEnc;

    @Column(name = "totp_enabled", nullable = false)
    private boolean totpEnabled;

    /** Dernier pas de temps accepté (anti-rejeu). */
    @Column(name = "totp_last_step", nullable = false)
    private long totpLastStep;

    /** Empreintes (HMAC) des codes de secours restants, séparées par des virgules. */
    @Column(name = "recovery_code_hashes", nullable = false)
    private String recoveryCodeHashes = "";

    public void clearTwoFactor() {
        totpEnabled = false;
        totpSecretEnc = null;
        totpLastStep = 0;
        recoveryCodeHashes = "";
    }

    public void revokeSessions() {
        tokenVersion++;
    }
}
