package sn.mbotaay.service;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Prévient PAR E-MAIL le titulaire d'un compte quand ses tentatives de connexion (ou de code 2FA) viennent d'être bloquées.
 * - envoyé seulement au titulaire réel (jamais à une adresse tapée au hasard) : la réponse HTTP reste identique, pas d'énumération ;
 * - en arrière-plan : le temps de réponse ne révèle pas si le compte existe ;
 * - au plus une alerte par compte et par heure ; sans SMTP configuré, rien n'est envoyé.
 */
@Service
public class SecurityAlertService {

    private static final Logger log = LoggerFactory.getLogger(SecurityAlertService.class);
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm 'UTC'").withZone(ZoneId.of("UTC"));

    private final MailService mail;
    private final AuthThrottle throttle;
    private final ExecutorService pool = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "security-alerts");
        t.setDaemon(true);
        return t;
    });

    public SecurityAlertService(MailService mail, AuthThrottle throttle) {
        this.mail = mail;
        this.throttle = throttle;
    }

    /** @param retryAfterSeconds durée du blocage qui vient de commencer */
    public void loginBlocked(String email, String fullName, String ip, long retryAfterSeconds, boolean durable) {
        alert("login", email, fullName, "de connexion", ip, retryAfterSeconds, durable);
    }

    public void twoFactorBlocked(String email, String fullName, String ip, long retryAfterSeconds, boolean durable) {
        alert("2fa", email, fullName, "de code de double authentification", ip, retryAfterSeconds, durable);
    }

    private void alert(String kind, String email, String fullName, String reason, String ip, long retryAfterSeconds, boolean durable) {
        String alertKind = durable ? kind + "_durable" : kind;
        if (retryAfterSeconds <= 0 || !mail.enabled() || !throttle.claimAlert(alertKind, email)) {
            return;
        }
        String wait = durable ? "jusqu'à une levée manuelle par le propriétaire de la plateforme"
                : retryAfterSeconds < 90 ? retryAfterSeconds + " secondes" : ((retryAfterSeconds + 59) / 60) + " minutes";
        String when = WHEN.format(java.time.Instant.now());
        pool.execute(() -> {
            try {
                mail.send(email, MailTemplates.blockedSubject(), MailTemplates.blockedBody(fullName, reason, ip, when, wait));
            } catch (RuntimeException e) {
                log.warn("Alerte de blocage non envoyée : {}", e.getMessage());
            }
        });
    }
}
