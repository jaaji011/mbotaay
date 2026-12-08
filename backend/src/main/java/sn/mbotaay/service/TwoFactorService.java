package sn.mbotaay.service;

import io.jsonwebtoken.JwtException;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import sn.mbotaay.domain.AppUser;
import sn.mbotaay.domain.Enums.OrgStatus;
import sn.mbotaay.domain.Enums.UserStatus;
import sn.mbotaay.domain.Organization;
import sn.mbotaay.repo.UserRepository;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.security.JwtService;
import sn.mbotaay.security.Role;
import sn.mbotaay.service.Exceptions.BusinessRuleException;
import sn.mbotaay.service.Exceptions.NotFoundException;
import sn.mbotaay.tenant.TenantContext;
import sn.mbotaay.web.Dtos.AuthResponse;

/**
 * Double authentification par application (TOTP) + codes de secours.
 * Le secret est chiffré en base ; les codes de secours ne sont conservés que sous forme d'empreintes ;
 * un code TOTP ne sert qu'une fois (anti-rejeu) ; les tentatives fausses sont limitées par compte et par IP.
 * Aucun secret, code ou empreinte n'est écrit dans le journal d'audit.
 */
@Service
public class TwoFactorService {

    private static final Logger log = LoggerFactory.getLogger(TwoFactorService.class);

    public record Status(boolean enabled, int recoveryCodesLeft) {}
    public record Setup(String secret, String otpauthUri) {}
    public record Enabled(List<String> recoveryCodes, AuthResponse session) {}

    private final UserRepository users;
    private final SecretCipher cipher;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final AuditService audit;
    private final AuthThrottle throttle;
    private final jakarta.persistence.EntityManager em;
    private final TransactionTemplate tx;
    private final sn.mbotaay.security.SessionValidator sessions;
    private final String issuer;
    private final SecurityAlertService alerts;
    private final RefreshTokenService refreshTokens;

    public TwoFactorService(UserRepository users, SecretCipher cipher, PasswordEncoder encoder, JwtService jwt, AuditService audit,
                            AuthThrottle throttle, jakarta.persistence.EntityManager em, PlatformTransactionManager txManager,
                            sn.mbotaay.security.SessionValidator sessions, @Value("${app.totp.issuer:Mbotaay}") String issuer,
                            SecurityAlertService alerts, RefreshTokenService refreshTokens) {
        this.alerts = alerts;
        this.refreshTokens = refreshTokens;
        this.users = users;
        this.cipher = cipher;
        this.encoder = encoder;
        this.jwt = jwt;
        this.audit = audit;
        this.throttle = throttle;
        this.em = em;
        this.tx = new TransactionTemplate(txManager);
        this.sessions = sessions;
        this.issuer = issuer;
    }

    @Transactional(readOnly = true)
    public Status status(AuthPrincipal actor) {
        AppUser u = load(actor);
        return new Status(u.isTotpEnabled(), RecoveryCodes.split(u.getRecoveryCodeHashes()).size());
    }

    /** Démarre l'activation : génère un secret (chiffré en base) à enregistrer dans l'application. N'active rien. */
    @Transactional
    public Setup setup(AuthPrincipal actor) {
        AppUser u = load(actor);
        if (u.isTotpEnabled()) {
            throw new BusinessRuleException("La double authentification est déjà active. Désactivez-la d'abord pour la reconfigurer.");
        }
        String secret = Totp.newSecret();
        u.setTotpSecretEnc(cipher.encrypt(secret));
        auditSecurityAction(actor, "TWO_FACTOR_SETUP_STARTED", u.getId());
        return new Setup(secret, Totp.otpauthUri(issuer, u.getEmail(), secret));
    }

    /** Confirme l'activation avec un premier code ; renvoie les codes de secours (UNE seule fois) et une nouvelle session. */
    @Transactional
    public Enabled enable(AuthPrincipal actor, String code, String ip) {
        AppUser u = load(actor);
        if (u.isTotpEnabled()) {
            throw new BusinessRuleException("La double authentification est déjà active.");
        }
        if (u.getTotpSecretEnc() == null) {
            throw new BusinessRuleException("Commencez par générer un secret.");
        }
        throttle.checkTwoFactor(ip, u.getId());
        long step = Totp.verify(cipher.decrypt(u.getTotpSecretEnc()), code, nowSeconds(), 0);
        if (step < 0) {
            throttle.twoFactorFailed(ip, u.getId());
            throw new BusinessRuleException("Code incorrect. Vérifiez l'heure de votre téléphone et réessayez.");
        }
        throttle.twoFactorSucceeded(u.getId());
        List<String> codes = RecoveryCodes.generate();
        u.setRecoveryCodeHashes(RecoveryCodes.join(codes.stream().map(cipher::fingerprint).toList()));
        u.setTotpLastStep(step);
        u.setTotpEnabled(true);
        u.revokeSessions();   // les autres appareils devront se reconnecter avec le second facteur
        auditSecurityAction(actor, "TWO_FACTOR_ENABLED", u.getId());
        return new Enabled(codes, session(u));
    }

    /** Désactive : exige le mot de passe ET un code (TOTP ou secours). */
    @Transactional
    public AuthResponse disable(AuthPrincipal actor, String password, String code, String ip) {
        AppUser u = load(actor);
        if (!u.isTotpEnabled()) {
            throw new BusinessRuleException("La double authentification n'est pas active.");
        }
        if (Role.requiresTwoFactorEnrollment(u.getRole(), false)) {
            throw new BusinessRuleException("La double authentification est obligatoire pour ce rôle.");
        }
        throttle.checkTwoFactor(ip, u.getId());
        if (!encoder.matches(password, u.getPasswordHash())) {
            throttle.twoFactorFailed(ip, u.getId());
            throw new BusinessRuleException("Mot de passe incorrect.");
        }
        if (!consumeCode(u, code)) {
            throttle.twoFactorFailed(ip, u.getId());
            throw new BusinessRuleException("Code incorrect.");
        }
        throttle.twoFactorSucceeded(u.getId());
        u.clearTwoFactor();
        u.revokeSessions();
        auditSecurityAction(actor, "TWO_FACTOR_DISABLED", u.getId());
        return session(u);
    }

    /** Seconde étape de la connexion. Message d'erreur unique pour tout échec. */
    public AuthResponse completeLogin(String challengeToken, String code, String ip) {
        JwtService.Parsed c;
        try {
            c = jwt.parseChallenge(challengeToken);
        } catch (JwtException | IllegalArgumentException e) {
            throw new BadCredentialsException("Identifiants invalides");
        }
        AuthPrincipal p = c.principal();
        throttle.checkTwoFactor(ip, p.userId());
        if (throttle.accountLocked(p.userId())) {
            throw new BadCredentialsException("Identifiants invalides");
        }
        if (!sessions.isValid(p.userId(), c.tokenVersion())) {
            throw new BadCredentialsException("Identifiants invalides");
        }
        TenantContext.set(p.organizationId(), p.role() == Role.PLATFORM_ADMIN);
        try {
            String[] who = new String[2];   // nom et e-mail du titulaire, pour l'alerte éventuelle
            AuthResponse ok = tx.execute(s -> {
                AppUser u = users.findById(p.userId()).orElse(null);
                if (u != null) {
                    who[0] = u.getFullName();
                    who[1] = u.getEmail();
                }
                if (u == null || !u.isTotpEnabled() || u.getStatus() != UserStatus.ACTIVE || u.getTokenVersion() != c.tokenVersion()) {
                    return null;
                }
                if (u.getOrganizationId() != null) {
                    Organization o = em.find(Organization.class, u.getOrganizationId());
                    if (o == null || o.getStatus() != OrgStatus.ACTIVE) {
                        return null;
                    }
                }
                if (!consumeCode(u, code)) {
                    return null;
                }
                auditSecurityAction(p, "LOGIN_TWO_FACTOR", u.getId());
                return session(u);
            });
            if (ok == null) {
                long blockedFor = throttle.twoFactorFailed(ip, p.userId());
                boolean durable = blockedFor > 0 && throttle.recordAccountStrike(p.userId(), "TWO_FACTOR");
                if (blockedFor > 0 && who[1] != null) {
                    alerts.twoFactorBlocked(who[1], who[0], ip, blockedFor, durable);
                }
                throw new BadCredentialsException("Code invalide");
            }
            throttle.twoFactorSucceeded(p.userId());
            return ok;
        } finally {
            TenantContext.clear();
        }
    }

    /** Accepte un code TOTP (une seule fois) ou un code de secours (retiré après usage). Modifie l'entité. */
    private boolean consumeCode(AppUser u, String submitted) {
        if (submitted == null) {
            return false;
        }
        if (RecoveryCodes.looksLikeRecoveryCode(submitted)) {
            List<String> left = RecoveryCodes.split(u.getRecoveryCodeHashes());
            String fp = cipher.fingerprint(submitted);
            boolean found = left.removeIf(h -> Totp.constantTimeEquals(h, fp));
            if (found) {
                u.setRecoveryCodeHashes(RecoveryCodes.join(left));
            }
            return found;
        }
        long step = Totp.verify(cipher.decrypt(u.getTotpSecretEnc()), submitted, nowSeconds(), u.getTotpLastStep());
        if (step < 0) {
            return false;
        }
        u.setTotpLastStep(step);
        return true;
    }

    private AuthResponse session(AppUser u) {
        em.flush();
        String refreshToken = refreshTokens.issue(u.getId(), u.getTokenVersion(), u.isMustChangePassword());
        return new AuthResponse(jwt.issue(u.getId(), u.getOrganizationId(), u.getRole(), u.isMustChangePassword(), u.getTokenVersion()),
                jwt.ttlSeconds(), u.getId(), u.getFullName(), u.getRole(), u.getOrganizationId(), u.isMustChangePassword(),
                null, null, refreshToken, Role.requiresTwoFactorEnrollment(u.getRole(), u.isTotpEnabled()), u.getSex());
    }

    private AppUser load(AuthPrincipal actor) {
        return users.findById(actor.userId()).orElseThrow(() -> new NotFoundException("Utilisateur introuvable"));
    }

    /** Le journal d'audit des associations exige un tenant ; les événements du propriétaire vont aux journaux plateforme. */
    private void auditSecurityAction(AuthPrincipal actor, String action, UUID userId) {
        if (actor.organizationId() == null) {
            log.warn("AUDIT PLATEFORME : {} par {} sur le compte {}", action, actor.userId(), userId);
        } else {
            audit.log(actor, action, "app_user", userId, java.util.Map.of());
        }
    }

    private static long nowSeconds() {
        return System.currentTimeMillis() / 1000;
    }
}
