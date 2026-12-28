package sn.mbotaay.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.service.Exceptions.BusinessRuleException;

/** Envoi et consommation atomique des codes d'inscription par e-mail. */
@Service
public class RegistrationEmailCodeService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final JdbcTemplate jdbc;
    private final MailService mail;
    private final AuthThrottle throttle;
    private final String secret;

    public RegistrationEmailCodeService(JdbcTemplate jdbc, MailService mail, AuthThrottle throttle,
            @Value("${app.registration.code-secret:}") String secret) {
        this.jdbc = jdbc;
        this.mail = mail;
        this.throttle = throttle;
        this.secret = secret;
    }

    public boolean available() { return mail.enabled() && secret != null && !secret.isBlank(); }

    @Transactional
    public void request(String email, String ip) {
        String normalized = normalize(email);
        if (!mail.enabled()) throw new BusinessRuleException("La vérification par e-mail n'est pas configurée sur ce serveur.");
        if (secret == null || secret.isBlank()) throw new BusinessRuleException("La vérification par e-mail n'est pas configurée sur ce serveur.");
        throttle.beginRegistrationCode(ip, normalized);
        String code = String.format(Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
        Boolean issued = jdbc.queryForObject("select auth_issue_registration_code(?, ?)", Boolean.class,
                normalized, digest(normalized, code));
        if (!Boolean.TRUE.equals(issued)) {
            throw new BusinessRuleException("Patientez une minute avant de demander un nouveau code.");
        }
        mail.send(normalized, MailTemplates.registrationCodeSubject(), MailTemplates.registrationCodeBody(code));
    }

    /** Appelé dans la transaction de création d'association : un code valide n'est consommé que si l'inscription aboutit. */
    public String consume(String email, String code) {
        String normalized = normalize(email);
        String result = jdbc.queryForObject("select auth_consume_registration_code(?, ?)", String.class,
                normalized, digest(normalized, code));
        return result == null ? "EXPIRED" : result;
    }

    private String digest(String email, String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((email + ":" + code).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Impossible de protéger le code d'inscription.", e);
        }
    }

    private static String normalize(String email) { return email.trim().toLowerCase(Locale.ROOT); }
}
