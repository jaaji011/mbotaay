package sn.mbotaay.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

    private final SecretKey key;
    private final Duration ttl;

    public JwtService(@Value("${app.jwt.secret}") String secret,
                      @Value("${app.jwt.ttl-minutes}") long ttlMinutes) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException(
                    "JWT_SECRET manquant ou trop court (32 octets minimum). Générez-en un : openssl rand -base64 48");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.ttl = Duration.ofMinutes(ttlMinutes);
    }

    public long ttlSeconds() {
        return ttl.toSeconds();
    }

    /** Jeton complet pour un compte à la version donnée. */
    public String issue(UUID userId, UUID organizationId, Role role, int tokenVersion) {
        return issue(userId, organizationId, role, false, tokenVersion);
    }

    /**
     * passwordChangeOnly : jeton limité au changement de mot de passe (mot de passe provisoire).
     * tokenVersion : version du compte au moment de l'émission ; si elle change, le jeton est refusé.
     */
    public String issue(UUID userId, UUID organizationId, Role role, boolean passwordChangeOnly, int tokenVersion) {
        Instant now = Instant.now();
        var builder = Jwts.builder()
                .subject(userId.toString())
                .claim("role", role.name())
                .claim("ver", tokenVersion)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(ttl)));
        if (organizationId != null) {
            builder.claim("org", organizationId.toString());
        }
        if (passwordChangeOnly) {
            builder.claim("pwd", true);
        }
        return builder.signWith(key).compact();
    }

    /** Jeton de défi (seconde étape de connexion) : 5 minutes, ne donne AUCUN accès à l'API. */
    public String issueChallenge(UUID userId, UUID organizationId, Role role, int tokenVersion) {
        Instant now = Instant.now();
        var builder = Jwts.builder()
                .subject(userId.toString())
                .claim("typ", "2fa")
                .claim("role", role.name())
                .claim("ver", tokenVersion)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(Duration.ofMinutes(5))));
        if (organizationId != null) {
            builder.claim("org", organizationId.toString());
        }
        return builder.signWith(key).compact();
    }

    /** @throws JwtException si ce n'est pas un jeton de défi valide */
    public Parsed parseChallenge(String token) {
        Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        if (!"2fa".equals(claims.get("typ", String.class))) {
            throw new JwtException("Ce n'est pas un jeton de défi");
        }
        return fromClaims(claims);
    }

    /** Contenu vérifié d'un jeton : identité, limitation « mot de passe provisoire » et version du compte. */
    public record Parsed(AuthPrincipal principal, boolean passwordChangeOnly, int tokenVersion) {}

    /** @throws JwtException si le jeton est invalide, falsifié ou expiré */
    public Parsed parseFull(String token) {
        Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        if (claims.get("typ") != null) {
            throw new JwtException("Un jeton de défi ne donne pas accès à l'API");
        }
        return fromClaims(claims);
    }

    private static Parsed fromClaims(Claims claims) {
        String org = claims.get("org", String.class);
        AuthPrincipal p = new AuthPrincipal(
                UUID.fromString(claims.getSubject()),
                org == null ? null : UUID.fromString(org),
                Role.valueOf(claims.get("role", String.class)));
        Integer ver = claims.get("ver", Integer.class);
        return new Parsed(p, Boolean.TRUE.equals(claims.get("pwd", Boolean.class)), ver == null ? 0 : ver);
    }

    /** @throws JwtException si le jeton est invalide, falsifié ou expiré */
    public AuthPrincipal parse(String token) {
        Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        if (claims.get("typ") != null) {
            throw new JwtException("Un jeton de défi ne donne pas accès à l'API");
        }
        String org = claims.get("org", String.class);
        return new AuthPrincipal(
                UUID.fromString(claims.getSubject()),
                org == null ? null : UUID.fromString(org),
                Role.valueOf(claims.get("role", String.class)));
    }
}
