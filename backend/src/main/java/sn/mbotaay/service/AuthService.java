package sn.mbotaay.service;

import jakarta.persistence.EntityManager;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import sn.mbotaay.domain.AppUser;
import sn.mbotaay.domain.Enums.OrgStatus;
import sn.mbotaay.domain.Enums.UserStatus;
import sn.mbotaay.domain.Organization;
import sn.mbotaay.repo.UserRepository;
import sn.mbotaay.repo.UserRepository.LoginRow;
import sn.mbotaay.security.JwtService;
import sn.mbotaay.security.Role;
import sn.mbotaay.service.Exceptions.ConflictException;
import sn.mbotaay.tenant.TenantContext;
import sn.mbotaay.web.Dtos.AuthResponse;
import sn.mbotaay.web.Dtos.LoginRequest;
import sn.mbotaay.web.Dtos.RegisterRequest;

@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final EntityManager em;
    private final TransactionTemplate tx;
    private final AuthThrottle throttle;
    private final TwoFactorService twoFactor;
    private final SecurityAlertService alerts;
    private final RefreshTokenService refreshTokens;
    /** Sert à égaliser le temps de réponse quand l'e-mail n'existe pas (anti-énumération de comptes). */
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder encoder, JwtService jwt,
                       EntityManager em, PlatformTransactionManager txManager,
                       AuthThrottle throttle, TwoFactorService twoFactor, SecurityAlertService alerts,
                       RefreshTokenService refreshTokens) {
        this.alerts = alerts;
        this.refreshTokens = refreshTokens;
        this.throttle = throttle;
        this.twoFactor = twoFactor;
        this.users = users;
        this.encoder = encoder;
        this.jwt = jwt;
        this.em = em;
        this.tx = new TransactionTemplate(txManager);
        this.dummyHash = encoder.encode("dummy-password-for-timing");
    }

    /** Inscription d'une association : crée l'organisation, son administrateur et un essai gratuit de 30 jours. */
    public AuthResponse register(RegisterRequest req, String ip) {
        throttle.countRegister(ip);
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        if (!users.findForLogin(email).isEmpty()) {
            throw new ConflictException("Un compte existe déjà avec cet e-mail.");
        }
        UUID orgId = UUID.randomUUID();
        // Le tenant est défini AVANT la transaction : la RLS autorise alors l'insertion de cette organisation.
        TenantContext.set(orgId, false);
        try {
            AppUser admin = tx.execute(status -> {
                em.persist(new Organization(orgId, req.organizationName().trim(), slugify(req.organizationName(), orgId)));
                AppUser u = new AppUser();
                u.setOrganizationId(orgId);
                u.setEmail(email);
                u.setPasswordHash(encoder.encode(req.password()));
                u.setFullName(req.adminFullName().trim());
                u.setSex(req.sex());
                u.setRole(Role.ORG_ADMIN);
                users.save(u);
                em.createNativeQuery("""
                        insert into subscription (organization_id, plan_id, status, starts_at, ends_at)
                        select :org, id, 'TRIAL', now(), now() + interval '30 days'
                        from subscription_plan where code = 'TRIAL'
                        """).setParameter("org", orgId).executeUpdate();
                return u;
            });
            return response(admin.getId(), admin.getFullName(), Role.ORG_ADMIN, orgId, false, 0, false, admin.getSex());
        } finally {
            TenantContext.clear();
        }
    }

    /** Étape 1. Si la double authentification est active : renvoie un défi (aucun accès), à compléter par {@link #loginSecondStep}. */
    public AuthResponse login(LoginRequest req, String ip) {
        throttle.checkLogin(ip, req.email());
        List<LoginRow> rows = users.findForLogin(req.email().trim());
        LoginRow u = rows.isEmpty() ? null : rows.get(0);

        if (u != null && throttle.accountLocked(u.getId())) {
            encoder.matches(req.password(), u.getPasswordHash());
            throw new BadCredentialsException("Identifiants invalides");
        }

        boolean passwordOk = encoder.matches(req.password(), u == null ? dummyHash : u.getPasswordHash());
        boolean allowed = u != null && passwordOk
                && UserStatus.ACTIVE.name().equals(u.getStatus())
                && (u.getOrgStatus() == null || OrgStatus.ACTIVE.name().equals(u.getOrgStatus()));
        if (!allowed) {
            // Message identique pour tous les cas d'échec.
            long blockedFor = throttle.loginFailed(ip, req.email());
            if (blockedFor > 0 && u != null && UserStatus.ACTIVE.name().equals(u.getStatus())) {
                boolean durable = throttle.recordAccountStrike(u.getId(), "LOGIN");
                // Ce sont les tentatives qui viennent de bloquer : on prévient le VRAI titulaire (en arrière-plan, réponse inchangée).
                alerts.loginBlocked(req.email().trim(), u.getFullName(), ip, blockedFor, durable);
            }
            throw new BadCredentialsException("Identifiants invalides");
        }
        throttle.loginSucceeded(u.getId(), ip, req.email());
        int version = u.getTokenVersion() == null ? 0 : u.getTokenVersion();
        if (Boolean.TRUE.equals(u.getTotpEnabled())) {
            return AuthResponse.challenge(jwt.issueChallenge(u.getId(), u.getOrganizationId(), Role.valueOf(u.getRole()), version));
        }
        return response(u.getId(), u.getFullName(), Role.valueOf(u.getRole()), u.getOrganizationId(),
                Boolean.TRUE.equals(u.getMustChangePassword()), u.getTokenVersion() == null ? 0 : u.getTokenVersion(),
                Boolean.TRUE.equals(u.getTotpEnabled()), u.getSex());
    }

    /** Étape 2 : code à 6 chiffres de l'application, ou code de secours. */
    public AuthResponse loginSecondStep(String challengeToken, String code, String ip) {
        return twoFactor.completeLogin(challengeToken, code, ip);
    }

    private AuthResponse response(UUID userId, String fullName, Role role, UUID orgId, boolean mustChangePassword,
                                  int tokenVersion, boolean twoFactorEnabled, String sex) {
        String refreshToken = refreshTokens.issue(userId, tokenVersion, mustChangePassword);
        return new AuthResponse(jwt.issue(userId, orgId, role, mustChangePassword, tokenVersion), jwt.ttlSeconds(), userId, fullName,
                role, orgId, mustChangePassword, null, null, refreshToken,
                Role.requiresTwoFactorEnrollment(role, twoFactorEnabled), sex);
    }

    private static String slugify(String name, UUID id) {
        String base = Normalizer.normalize(name, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-|-$)", "");
        if (base.length() > 40) {
            base = base.substring(0, 40);
        }
        return base + "-" + id.toString().substring(0, 6);
    }
}
