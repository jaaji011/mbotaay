package sn.mbotaay.web;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import sn.mbotaay.web.Dtos.AuthResponse;

/** Garde le jeton long dans un cookie HttpOnly ; le navigateur ne le remet jamais au JavaScript. */
@Component
public class RefreshCookieService {

    public static final String NAME = "mbotaay_refresh";

    private final int ttlDays;
    private final boolean secure;

    public RefreshCookieService(@Value("${app.jwt.refresh-ttl-days:30}") int ttlDays,
                                @Value("${app.security.secure-cookies:false}") boolean secure) {
        this.ttlDays = ttlDays;
        this.secure = secure;
    }

    public void setFor(HttpServletResponse response, AuthResponse auth) {
        String token = auth.refreshToken();
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.setHeader(HttpHeaders.PRAGMA, "no-cache");
        response.addHeader(HttpHeaders.SET_COOKIE, cookie(token, token == null ? 0 : ttlDays * 24 * 60 * 60L).toString());
    }

    public void clear(HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookie("", 0).toString());
    }

    public String read(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        for (Cookie cookie : cookies) if (NAME.equals(cookie.getName())) return cookie.getValue();
        return null;
    }

    private ResponseCookie cookie(String value, long maxAgeSeconds) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Strict")
                .path("/api/v1/auth")
                .maxAge(Duration.ofSeconds(maxAgeSeconds))
                .build();
    }
}
