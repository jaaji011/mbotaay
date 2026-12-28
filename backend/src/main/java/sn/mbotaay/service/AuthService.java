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
import sn.mbotaay.service.Exceptions.BusinessRuleException;
import sn.mbotaay.tenant.TenantContext;
import sn.mbotaay.web.Dtos.AuthResponse;
import sn.mbotaay.web.Dtos.LoginRequest;
import sn.mbotaay.web.Dtos.RegisterRequest;

@Service
public class AuthService {

    private final AdminLoginCodeService adminCodes;
    private final sn.mbotaay.security.SessionValidator sessions;
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final EntityManager em;
    private final TransactionTemplate tx;
    private final AuthThrottle throttle;
    private final SecurityAlertService alerts;
    private final RefreshTokenService refreshTokens;
    private final RegistrationEmailCodeService registrationCodes;
    /** Sert à égaliser le temps de réponse quand l'e-mail n'existe pas (anti-énumération de comptes). */
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder encoder, JwtService jwt,
                       EntityManager em, PlatformTransactionManager txManager,
                       AuthThrottle throttle, SecurityAlertService alerts,
                       RefreshTokenService refreshTokens, RegistrationEmailCodeService registrationCodes,
                       AdminLoginCodeService adminCodes, sn.mbotaay.security.SessionValidator sessions) {
        this.adminCodes = adminCodes;
        this.sessions = sessions;
        this.alerts = alerts;
        this.refreshTokens = refreshTokens;
        this.registrationCodes = registrationCodes;
        this.throttle = throttle;
        this.users = users;
        this.encoder = encoder;
        this.jwt = jwt;
        this.em = em;
        this.tx = new TransactionTemplate(txManager);
        this.dummyHash = encoder.encode("dummy-password-for-timing");
    }

    public boolean emailVerificationAvailable() { return registrationCodes.available(); }

    public void requestRegistrationCode(String email, String ip) {
        registrationCodes.request(email, ip);
    }

    private record RegistrationResult(AppUser admin, String failure) {}

    /** Inscription d'une association après validation du code envoyé à l'adresse e-mail. */
    public AuthResponse register(RegisterRequest req, String ip) {
        throttle.countRegister(ip);
        UserRules.validateNewPassword(null, req.password());
        String email = req.email() == null || req.email().isBlank() ? null : req.email().trim().toLowerCase(Locale.ROOT);
        if (email != null && !users.findForLogin(email).isEmpty()) {
            throw new ConflictException("Un compte existe déjà avec cet e-mail.");
        }
        UUID orgId = UUID.randomUUID();
        // Le tenant est défini AVANT la transaction : la RLS autorise alors l'insertion de cette organisation.
        TenantContext.set(orgId, false);
        try {
            RegistrationResult result = tx.execute(status -> {
                String codeStatus = registrationCodes.consume(email, req.verificationCode());
                if (!"VALID".equals(codeStatus)) return new RegistrationResult(null, switch (codeStatus) {
                    case "INVALID" -> "Le code de vérification est incorrect. Il vous reste un nombre limité d'essais.";
                    case "LOCKED" -> "Trop de codes incorrects. Demandez un nouveau code après le délai de renvoi.";
                    default -> "Le code de vérification a expiré. Demandez-en un nouveau.";
                });
                em.persist(new Organization(orgId, req.organizationName().trim(), slugify(req.organizationName(), orgId)));
                AppUser u = new AppUser();
                u.setOrganizationId(orgId);
                u.setEmail(email);
                u.setPasswordHash(encoder.encode(req.password()));
                u.setFullName(req.adminFullName().trim());
                u.setSex(req.sex());
                u.setRole(Role.ORG_ADMIN);
                users.save(u);
                int trialCreated = em.createNativeQuery("""
                        insert into subscription (organization_id, plan_id, status, starts_at, ends_at)
                        select :org, id, 'TRIAL', now(), now() + interval '30 days'
                        from subscription_plan where code = 'TRIAL' and active
                        """).setParameter("org", orgId).executeUpdate();
                if (trialCreated != 1) {
                    throw new IllegalStateException("Le forfait d'essai est indisponible. Contactez l'administrateur de la plateforme.");
                }
                return new RegistrationResult(u, null);
            });
            if (result == null || result.failure() != null) {
                throw new BusinessRuleException(result == null ? "La vérification de l'adresse e-mail a échoué." : result.failure());
            }
            AppUser admin = result.admin();
            return response(admin.getId(), admin.getFullName(), Role.ORG_ADMIN, orgId,
                    admin.isMustChangePassword(), admin.getTokenVersion(), admin.getSex());
        } finally {
            TenantContext.clear();
        }
    }

    /** Connexion provisoire par e-mail et mot de passe. */
    public AuthResponse login(LoginRequest req, String ip) {
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        String loginKey = email;
        throttle.checkLogin(ip, loginKey);
        List<LoginRow> rows = users.findForLogin(email);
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
            long blockedFor = throttle.loginFailed(ip, loginKey);
            if (blockedFor > 0 && u != null && UserStatus.ACTIVE.name().equals(u.getStatus())) {
                boolean durable = throttle.recordAccountStrike(u.getId(), "LOGIN");
                // Ce sont les tentatives qui viennent de bloquer : on prévient le VRAI titulaire (en arrière-plan, réponse inchangée).
                if (u.getEmail() != null) alerts.loginBlocked(u.getEmail(), u.getFullName(), ip, blockedFor, durable);
            }
            throw new BadCredentialsException("Identifiants invalides");
        }
        throttle.loginSucceeded(u.getId(), ip, loginKey);
        int version = u.getTokenVersion() == null ? 0 : u.getTokenVersion();
        Role role = Role.valueOf(u.getRole());
        if (role == Role.ORG_ADMIN || role == Role.PLATFORM_ADMIN) {
            adminCodes.send(u.getId(), email, ip);
            return new AuthResponse(null, 0, null, null, null, null, false, null, null,
                    jwt.issueChallenge(u.getId(), u.getOrganizationId(), role, version));
        }
        return response(u.getId(), u.getFullName(), role, u.getOrganizationId(),
                Boolean.TRUE.equals(u.getMustChangePassword()), version, u.getSex());
    }

    /** Échange un défi signé et un code à usage unique contre une session complète. */
    public AuthResponse verifyAdminLogin(String challenge, String code, String ip) {
        sn.mbotaay.security.JwtService.Parsed parsed;
        try { parsed = jwt.parseChallenge(challenge); }
        catch (RuntimeException e) { throw new BadCredentialsException("Défi invalide ou expiré."); }
        var principal = parsed.principal();
        if ((principal.role() != Role.ORG_ADMIN && principal.role() != Role.PLATFORM_ADMIN)
                || !sessions.isValid(principal.userId(), parsed.tokenVersion())) {
            throw new BadCredentialsException("Défi invalide ou expiré.");
        }
        adminCodes.verify(principal.userId(), code, ip);
        TenantContext.set(principal.organizationId(), principal.role() == Role.PLATFORM_ADMIN);
        try {
            return tx.execute(status -> {
                AppUser user = users.findById(principal.userId())
                        .orElseThrow(() -> new BadCredentialsException("Compte indisponible."));
                if (user.getRole() != principal.role() || user.getTokenVersion() != parsed.tokenVersion())
                    throw new BadCredentialsException("Défi révoqué.");
                return response(user.getId(), user.getFullName(), user.getRole(), user.getOrganizationId(),
                        user.isMustChangePassword(), user.getTokenVersion(), user.getSex());
            });
        } finally { TenantContext.clear(); }
    }
    private AuthResponse response(UUID userId, String fullName, Role role, UUID orgId, boolean mustChangePassword,
                                  int tokenVersion, String sex) {
        String refreshToken = refreshTokens.issue(userId, tokenVersion, mustChangePassword);
        return new AuthResponse(jwt.issue(userId, orgId, role, mustChangePassword, tokenVersion), jwt.ttlSeconds(), userId, fullName,
                role, orgId, mustChangePassword, refreshToken, sex);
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
