package sn.mbotaay.service;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.service.Exceptions.BusinessRuleException;

/** Codes de connexion administrateur, séparés des codes d'inscription. */
@Service
public class AdminLoginCodeService {
    private final JdbcTemplate jdbc;
    private final MailService mail;
    private final AuthThrottle throttle;
    private final String secret;
    private final SecureRandom random = new SecureRandom();

    public AdminLoginCodeService(JdbcTemplate jdbc, MailService mail, AuthThrottle throttle,
            @Value("${app.jwt.secret}") String secret) {
        this.jdbc = jdbc;
        this.mail = mail;
        this.throttle = throttle;
        this.secret = secret;
    }

    @Transactional
    public void send(UUID userId, String email, String ip) {
        if (!mail.enabled()) throw new BusinessRuleException("La vérification administrateur nécessite un service e-mail configuré.");
        throttle.checkTwoFactor(ip, userId);
        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        String key = "admin-login:" + userId;
        Boolean issued = jdbc.queryForObject("select auth_issue_registration_code(?, ?)", Boolean.class, key, digest(key, code));
        if (!Boolean.TRUE.equals(issued)) throw new BusinessRuleException("Patientez une minute avant de demander un nouveau code.");
        mail.send(email, "Code de connexion administrateur Mbotaay",
                "Votre code de connexion est " + code + ". Il expire dans 5 minutes. Ne le partagez pas.");
    }

    // Sans transaction englobante afin de conserver le compteur d'essais en cas d'échec.
    public void verify(UUID userId, String code, String ip) {
        throttle.checkTwoFactor(ip, userId);
        if (code == null || !code.matches("[0-9]{6}")) throw new BadCredentialsException("Code invalide.");
        String key = "admin-login:" + userId;
        String result = jdbc.queryForObject("select auth_consume_registration_code(?, ?)", String.class, key, digest(key, code));
        if (!"VALID".equals(result)) {
            throttle.twoFactorFailed(ip, userId);
            throw new BadCredentialsException("Code invalide ou expiré.");
        }
        throttle.twoFactorSucceeded(userId);
    }

    private String digest(String key, String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((key + ":" + code).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
