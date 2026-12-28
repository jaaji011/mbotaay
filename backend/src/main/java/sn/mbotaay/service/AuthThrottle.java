package sn.mbotaay.service;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import sn.mbotaay.service.Exceptions.RateLimitUnavailableException;
import sn.mbotaay.service.Exceptions.TooManyRequestsException;

/**
 * Limitation des tentatives sur les routes publiques (connexion, mot de passe oublié, réinitialisation, inscription, 2FA).
 * Les échecs de connexion sont comptés par IP ET par couple IP + e-mail : un attaquant ne peut donc pas verrouiller
 * le compte d'autrui depuis une autre adresse. Un succès remet à zéro le compteur du couple.
 * Les compteurs vivent dans le {@link RateStore} (PostgreSQL par défaut : partagés entre instances).
 * Si PostgreSQL est momentanément inaccessible, les opérations sensibles échouent temporairement au lieu de contourner la limite.
 */
@Component
public class AuthThrottle {

    private static final Logger log = LoggerFactory.getLogger(AuthThrottle.class);
    private static final long QUARTER = 15 * 60;
    private static final long HOUR = 60 * 60;

    /** Noms des compteurs (aussi lus par la migration V10 et l'écran d'administration). */
    public static final String LOGIN_IP = "login_ip";
    public static final String LOGIN_ACCOUNT = "login_account";
    public static final String FORGOT = "forgot";
    public static final String RESET = "reset";
    public static final String REGISTER = "register";
    public static final String TWO_FACTOR = "twofactor";
    public static final String TWO_FACTOR_IP = "twofactor_ip";

    private final RateStore store;
    private final boolean enabled;
    private final boolean trustProxy;
    private final int loginIpMax;
    private final int loginAccountMax;
    private final int forgotMax;
    private final int resetMax;
    private final int registerMax;
    private final int twoFactorMax;

    public AuthThrottle(RateStore store,
                        @Value("${app.rate-limit.enabled:true}") boolean enabled,
                        @Value("${app.rate-limit.trust-proxy:false}") boolean trustProxy,
                        @Value("${app.rate-limit.login-ip-max:30}") int loginIpMax,
                        @Value("${app.rate-limit.login-account-max:5}") int loginAccountMax,
                        @Value("${app.rate-limit.forgot-max:5}") int forgotMax,
                        @Value("${app.rate-limit.reset-max:20}") int resetMax,
                        @Value("${app.rate-limit.register-max:10}") int registerMax,
                        @Value("${app.rate-limit.twofactor-max:5}") int twoFactorMax) {
        this.store = store;
        this.enabled = enabled;
        this.trustProxy = trustProxy;
        this.loginIpMax = loginIpMax;
        this.loginAccountMax = loginAccountMax;
        this.forgotMax = forgotMax;
        this.resetMax = resetMax;
        this.registerMax = registerMax;
        this.twoFactorMax = twoFactorMax;
    }

    public String ip(HttpServletRequest request) {
        return ClientIp.resolve(request.getRemoteAddr(), request.getHeader("X-Forwarded-For"), trustProxy);
    }

    // ---- connexion
    public void checkLogin(String ip, String email) {
        block(LOGIN_IP, ip, loginIpMax, QUARTER);
        block(LOGIN_ACCOUNT, accountKey(ip, email), loginAccountMax, QUARTER);
    }

    /** @return le nombre de secondes de blocage si CET échec vient de bloquer le couple IP + e-mail, sinon 0 */
    public long loginFailed(String ip, String email) {
        if (!enabled) return 0;
        return failOpen(() -> {
            store.record(LOGIN_IP, ip, loginIpMax, QUARTER);
            store.record(LOGIN_ACCOUNT, accountKey(ip, email), loginAccountMax, QUARTER);
            return store.retryAfter(LOGIN_ACCOUNT, accountKey(ip, email), loginAccountMax, QUARTER);
        });
    }

    /** Un compte verrouillé après des blocages répétés reste fermé même si le limiteur temporaire est désactivé. */
    public boolean accountLocked(UUID userId) {
        try {
            return store.accountLocked(userId);
        } catch (DataAccessException e) {
            log.error("Impossible de vérifier le verrouillage durable du compte {}", userId, e);
            return true; // fail closed : une panne de stockage ne contourne jamais un verrouillage existant.
        }
    }

    public boolean recordAccountStrike(UUID userId, String bucket) {
        try {
            return store.recordAccountStrike(userId, bucket);
        } catch (DataAccessException e) {
            log.error("Impossible d'enregistrer un blocage durable pour le compte {}", userId, e);
            return false;
        }
    }

    public void loginSucceeded(UUID userId, String ip, String email) {
        safely(() -> store.clear(LOGIN_ACCOUNT, accountKey(ip, email)));
        safely(() -> store.clearAccountStrikes(userId, "LOGIN"));
    }

    // ---- routes où chaque appel compte (pas seulement les échecs)
    public void countForgotPassword(String ip) { hit(FORGOT, ip, forgotMax, HOUR); }
    public void countReset(String ip) { hit(RESET, ip, resetMax, HOUR); }
    public void countRegister(String ip) { hit(REGISTER, ip, registerMax, HOUR); }
    public void beginRegistrationCode(String ip, String email) {
        hit("register_code_ip", ip, registerMax, HOUR);
        hit("register_code_email", email == null ? "" : email.trim().toLowerCase(Locale.ROOT), 5, HOUR);
    }

    // ---- seconde étape / vérifications 2FA : échecs comptés par compte ET par IP
    public void checkTwoFactor(String ip, UUID userId) {
        block(TWO_FACTOR, userId.toString(), twoFactorMax, QUARTER);
        block(TWO_FACTOR_IP, ip, loginIpMax, QUARTER);
    }

    /** Limite les renvois d'OTP même quand le mot de passe est correct. */
    public void beginWhatsAppVerification(String ip, UUID userId) {
        hit("whatsapp_send", userId.toString(), 5, QUARTER);
        hit("whatsapp_send_ip", ip, loginIpMax, QUARTER);
        checkTwoFactor(ip, userId);
    }

    /** @return le nombre de secondes de blocage si CET échec vient de bloquer le compte, sinon 0 */
    public long twoFactorFailed(String ip, UUID userId) {
        if (!enabled) return 0;
        return failOpen(() -> {
            store.record(TWO_FACTOR, userId.toString(), twoFactorMax, QUARTER);
            store.record(TWO_FACTOR_IP, ip, loginIpMax, QUARTER);
            return store.retryAfter(TWO_FACTOR, userId.toString(), twoFactorMax, QUARTER);
        });
    }

    /** Une seule alerte par compte et par heure, quelle que soit l'origine des tentatives (évite d'inonder la boîte de la victime). */
    public boolean claimAlert(String kind, String accountKey) {
        if (!enabled) return false;
        return failOpen(() -> store.hit("alert_" + kind, accountKey.toLowerCase(Locale.ROOT), 1, HOUR)) == 0;
    }

    public void twoFactorSucceeded(UUID userId) {
        safely(() -> store.clear(TWO_FACTOR, userId.toString()));
        safely(() -> store.clearAccountStrikes(userId, "TWO_FACTOR"));
    }

    // ---- interne
    private void hit(String bucket, String key, int max, long window) {
        if (!enabled) return;
        long wait = failOpen(() -> store.hit(bucket, key, max, window));
        if (wait > 0) {
            throw new TooManyRequestsException(wait);
        }
    }

    private void block(String bucket, String key, int max, long window) {
        if (!enabled) return;
        long wait = failOpen(() -> store.retryAfter(bucket, key, max, window));
        if (wait > 0) {
            throw new TooManyRequestsException(wait);
        }
    }

    private void safely(Runnable r) {
        if (!enabled) return;
        try {
            r.run();
        } catch (DataAccessException e) {
            log.warn("Limitation des tentatives indisponible (action ignorée) : {}", e.getMessage());
        }
    }

    private long failOpen(java.util.function.LongSupplier s) {
        try {
            return s.getAsLong();
        } catch (DataAccessException e) {
            log.error("Limitation des tentatives indisponible ; opération sensible refusée.", e);
            throw new RateLimitUnavailableException();
        }
    }

    private static String accountKey(String ip, String email) {
        return ip + "|" + (email == null ? "" : email.trim().toLowerCase(Locale.ROOT));
    }
}
