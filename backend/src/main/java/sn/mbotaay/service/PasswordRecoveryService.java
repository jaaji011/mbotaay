package sn.mbotaay.service;

import java.util.HashMap;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import sn.mbotaay.repo.UserRepository;
import sn.mbotaay.repo.UserRepository.LoginRow;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.security.Role;
import sn.mbotaay.service.Exceptions.BusinessRuleException;
import sn.mbotaay.tenant.TenantContext;

/** « Mot de passe oublié » et choix du mot de passe par lien (invitation). Aucune information sur l'existence d'un compte n'est divulguée. */
@Service
public class PasswordRecoveryService {

    private static final Logger log = LoggerFactory.getLogger(PasswordRecoveryService.class);

    private final UserRepository users;
    private final TokenStore tokens;
    private final MailService mail;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final String publicUrl;
    private final int resetTtlMinutes;

    public PasswordRecoveryService(UserRepository users, TokenStore tokens, MailService mail, PasswordEncoder encoder,
                                   AuditService audit, PlatformTransactionManager txManager,
                                   @Value("${app.public-url}") String publicUrl,
                                   @Value("${app.reset-ttl-minutes:60}") int resetTtlMinutes) {
        this.users = users;
        this.tokens = tokens;
        this.mail = mail;
        this.encoder = encoder;
        this.audit = audit;
        this.tx = new TransactionTemplate(txManager);
        this.publicUrl = publicUrl;
        this.resetTtlMinutes = resetTtlMinutes;
    }

    public boolean resetByEmailAvailable() {
        return mail.enabled();
    }

    /**
     * Envoie un lien de réinitialisation si le compte existe et est actif. Dans TOUS les cas la réponse est identique
     * (pas d'énumération de comptes). Un nouveau lien n'est émis qu'une fois par minute et par compte.
     */
    public void requestReset(String email) {
        if (!mail.enabled()) {
            return;
        }
        try {
            List<LoginRow> rows = users.findForLogin(email.trim());
            if (rows.isEmpty()) {
                return;
            }
            LoginRow u = rows.get(0);
            boolean active = "ACTIVE".equals(u.getStatus()) && (u.getOrgStatus() == null || "ACTIVE".equals(u.getOrgStatus()));
            if (!active) {
                return;
            }
            String token = TokenCodec.newToken();
            if (tx.execute(s -> tokens.issue(u.getId(), TokenCodec.hash(token), "RESET", resetTtlMinutes))) {
                mail.send(email.trim(), MailTemplates.resetSubject(),
                        MailTemplates.resetBody(u.getFullName(), MailTemplates.link(publicUrl, token), resetTtlMinutes));
            }
        } catch (RuntimeException e) {
            // Volontairement muet côté client : la réponse ne doit pas révéler si le compte existe.
            log.warn("Réinitialisation par e-mail non effectuée : {}", e.getMessage());
        }
    }

    /** Définit le mot de passe à partir d'un lien (invitation ou oubli). Le lien ne sert qu'une fois ; toutes les sessions ouvertes sont révoquées. */
    public void complete(String token, String newPassword) {
        UserRules.validateNewPassword(null, newPassword);
        var consumed = tx.execute(s -> tokens.consume(TokenCodec.hash(token), encoder.encode(newPassword)));
        if (consumed == null || consumed.isEmpty()) {
            throw new BusinessRuleException("Ce lien est invalide ou a expiré. Demandez-en un nouveau.");
        }
        var u = consumed.get();
        TenantContext.set(u.organizationId(), u.role() == Role.PLATFORM_ADMIN);
        try {
            tx.executeWithoutResult(s ->
                    audit.log(new AuthPrincipal(u.userId(), u.organizationId(), u.role()), "USER_PASSWORD_SET_BY_LINK", "app_user", u.userId(), new HashMap<>()));
        } finally {
            TenantContext.clear();
        }
    }
}
