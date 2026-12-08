package sn.mbotaay.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import sn.mbotaay.service.SecretCipher;

@Configuration
public class TwoFactorConfig {

    /** Clé dédiée (TOTP_ENCRYPTION_KEY) ; à défaut, dérivée du secret JWT. Changer la clé rend les secrets 2FA existants illisibles. */
    @Bean
    SecretCipher secretCipher(@Value("${app.totp.key:}") String key, @Value("${app.jwt.secret}") String jwtSecret) {
        return new SecretCipher(key == null || key.isBlank() ? "totp-derived|" + jwtSecret : key);
    }
}
