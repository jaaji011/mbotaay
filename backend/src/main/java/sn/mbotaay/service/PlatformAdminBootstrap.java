package sn.mbotaay.service;

import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import sn.mbotaay.domain.AppUser;
import sn.mbotaay.repo.UserRepository;
import sn.mbotaay.security.Role;
import sn.mbotaay.tenant.TenantContext;

/** Crée le compte propriétaire de la plateforme au premier démarrage (variables d'environnement). */
@Component
public class PlatformAdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PlatformAdminBootstrap.class);

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final TransactionTemplate tx;
    private final String email;
    private final String phone;
    private final String password;

    public PlatformAdminBootstrap(UserRepository users, PasswordEncoder encoder, PlatformTransactionManager txManager,
                                  @Value("${app.platform-admin.email:}") String email,
                                  @Value("${app.platform-admin.phone:}") String phone,
                                  @Value("${app.platform-admin.password:}") String password) {
        this.users = users;
        this.encoder = encoder;
        this.tx = new TransactionTemplate(txManager);
        this.email = email;
        this.phone = phone;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email.isBlank() || password.isBlank()) {
            return;
        }
        String normalizedEmail = email == null || email.isBlank() ? null : email.trim().toLowerCase(Locale.ROOT);
        String normalizedPhone = phone == null || phone.isBlank() ? null : PhoneNormalizer.e164(phone, "221");
        if (phone != null && !phone.isBlank() && normalizedPhone == null) throw new IllegalStateException("PLATFORM_ADMIN_PHONE doit être un numéro valide.");
        TenantContext.set(null, true);
        try {
            if (normalizedEmail != null) {
                var existing = users.findForLogin(normalizedEmail);
                if (!existing.isEmpty()) {
                    if (normalizedPhone != null && existing.get(0).getPhone() == null) {
                        users.findById(existing.get(0).getId()).ifPresent(u -> { u.setPhone(normalizedPhone); users.saveAndFlush(u); });
                    }
                    return;
                }
            }
            if (normalizedPhone != null && !users.findForPhoneLogin(normalizedPhone).isEmpty()) return;
            tx.executeWithoutResult(status -> {
                AppUser u = new AppUser();
                u.setEmail(normalizedEmail);
                u.setPhone(normalizedPhone);
                u.setPasswordHash(encoder.encode(password));
                u.setFullName("Propriétaire de la plateforme");
                u.setRole(Role.PLATFORM_ADMIN);
                users.save(u);
            });
            log.info("Compte propriétaire de la plateforme créé.");
        } finally {
            TenantContext.clear();
        }
    }
}
