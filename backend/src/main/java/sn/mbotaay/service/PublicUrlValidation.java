package sn.mbotaay.service;

import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Vérifie l'adresse utilisée dans les liens envoyés aux utilisateurs. */
@Component
public class PublicUrlValidation {
    public PublicUrlValidation(@Value("${app.public-url}") String url,
                               @Value("${app.require-public-url:false}") boolean requirePublicUrl,
                               @Value("${app.security.secure-cookies:false}") boolean secureCookies,
                               @Value("${app.rate-limit.enabled:true}") boolean rateLimitEnabled,
                               @Value("${app.rate-limit.store:database}") String rateLimitStore) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("APP_PUBLIC_URL doit être une URL valide.", e);
        }
        String host = uri.getHost();
        if (host == null || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                || !("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))) {
            throw new IllegalStateException("APP_PUBLIC_URL doit être une adresse HTTP ou HTTPS valide.");
        }
        if (requirePublicUrl && (!"https".equalsIgnoreCase(uri.getScheme()) || host.equalsIgnoreCase("localhost")
                || host.endsWith(".localhost") || host.startsWith("127.") || host.equals("0.0.0.0")
                || host.equals("[::1]") || host.equals("::1"))) {
            throw new IllegalStateException("En production, APP_PUBLIC_URL doit utiliser une adresse HTTPS accessible aux membres.");
        }
        if (requirePublicUrl && !secureCookies) {
            throw new IllegalStateException("En production, SECURE_COOKIES doit être activé.");
        }
        if (requirePublicUrl && !rateLimitEnabled) {
            throw new IllegalStateException("En production, RATE_LIMIT_ENABLED ne peut pas être désactivé.");
        }
        if (requirePublicUrl && !"database".equalsIgnoreCase(rateLimitStore)) {
            throw new IllegalStateException("En production, RATE_LIMIT_STORE doit utiliser database pour partager les compteurs.");
        }
    }
}
