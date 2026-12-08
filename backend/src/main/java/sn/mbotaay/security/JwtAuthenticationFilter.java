package sn.mbotaay.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import sn.mbotaay.tenant.TenantContext;

/**
 * Valide le JWT, remplit le contexte de sécurité ET le contexte tenant.
 * Le tenant provient exclusivement du jeton signé. Le contexte est TOUJOURS nettoyé en sortie.
 * (Instancié dans SecurityConfig : ce n'est volontairement pas un @Component.)
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwt;
    private final SessionValidator sessions;
    private final PermissionResolver permissions;
    private final sn.mbotaay.service.SubscriptionAccessService subscriptions;

    public JwtAuthenticationFilter(JwtService jwt, SessionValidator sessions, PermissionResolver permissions,
                                   sn.mbotaay.service.SubscriptionAccessService subscriptions) {
        this.jwt = jwt;
        this.sessions = sessions;
        this.permissions = permissions;
        this.subscriptions = subscriptions;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            String header = request.getHeader("Authorization");
            if (header != null && header.startsWith("Bearer ")) {
                try {
                    JwtService.Parsed parsed = jwt.parseFull(header.substring(7));
                    AuthPrincipal p = parsed.principal();
                    SessionValidator.Validation validation = sessions.validate(p.userId(), parsed.tokenVersion());
                    if (!validation.valid()) {
                        throw new IllegalStateException("Session révoquée ou compte inactif");
                    }
                    // Mot de passe provisoire : AUCUNE autre permission que le changement de mot de passe.
                    TenantContext.set(p.organizationId(), p.role() == Role.PLATFORM_ADMIN);
                    boolean requiresTwoFactor = !validation.twoFactorEnabled()
                            && (p.role() == Role.PLATFORM_ADMIN || p.role() == Role.ORG_ADMIN || p.role() == Role.TREASURER);
                    List<SimpleGrantedAuthority> authorities = parsed.passwordChangeOnly()
                            ? List.of(new SimpleGrantedAuthority(Permission.CHANGE_PASSWORD.name()))
                            : requiresTwoFactor
                                    ? List.of(new SimpleGrantedAuthority(Permission.CHANGE_PASSWORD.name()),
                                            new SimpleGrantedAuthority(Permission.SECURITY_SELF.name()))
                            : java.util.stream.Stream.concat(permissions.resolve(p.userId(), p.organizationId(), p.role()).stream(), java.util.stream.Stream.of(Permission.CHANGE_PASSWORD, Permission.SECURITY_SELF))
                                    .map(perm -> new SimpleGrantedAuthority(perm.name()))
                                    .toList();
                    SecurityContextHolder.getContext()
                            .setAuthentication(new UsernamePasswordAuthenticationToken(p, null, authorities));
                    if (p.organizationId() != null && !isReadOrBillingRequest(request)
                            && !subscriptions.hasActivePeriod(p.organizationId())) {
                        response.setStatus(402);
                        response.setContentType("application/problem+json");
                        response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"Abonnement expiré\",\"status\":402,\"detail\":\"Consultez la facturation pour renouveler l’abonnement.\"}");
                        return;
                    }
                } catch (RuntimeException e) {
                    // Jeton invalide ou expiré : la requête reste anonyme (=> 401 sur les routes protégées)
                    SecurityContextHolder.clearContext();
                }
            }
            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
            SecurityContextHolder.clearContext();
        }
    }

    private static boolean isReadOrBillingRequest(HttpServletRequest request) {
        String method = request.getMethod();
        if ("GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method)) return true;
        String path = request.getRequestURI();
        return path.equals("/api/v1/billing/invoices")
                || path.equals("/api/v1/account/password")
                || path.startsWith("/api/v1/account/2fa/")
                || path.equals("/api/v1/account/2fa");
    }
}
