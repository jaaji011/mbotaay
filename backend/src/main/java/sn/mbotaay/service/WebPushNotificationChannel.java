package sn.mbotaay.service;

import java.security.Security;
import java.util.List;
import nl.martijndwars.webpush.Notification;
import nl.martijndwars.webpush.PushService;
import org.apache.http.util.EntityUtils;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.WebPushSubscription;
import sn.mbotaay.repo.WebPushSubscriptionRepository;

/** Sends short, encrypted Web Push payloads; the phone chooses the notification sound. */
@Component
public class WebPushNotificationChannel implements NotificationChannel {
    private final WebPushSubscriptionRepository subscriptions;
    private final WebPushSubscriptionCrypto crypto;
    private final PushService push;
    private final boolean enabled;

    public WebPushNotificationChannel(WebPushSubscriptionRepository subscriptions, WebPushSubscriptionCrypto crypto,
            @Value("${app.notifications.web-push.public-key:}") String publicKey,
            @Value("${app.notifications.web-push.private-key:}") String privateKey,
            @Value("${app.notifications.web-push.subject:mailto:no-reply@mbotaay.sn}") String subject) {
        this.subscriptions = subscriptions;
        this.crypto = crypto;
        if (publicKey.isBlank() && privateKey.isBlank()) {
            this.push = null;
            this.enabled = false;
        } else {
            if (publicKey.isBlank() || privateKey.isBlank()) {
                throw new IllegalStateException("WEB_PUSH_PUBLIC_KEY et WEB_PUSH_PRIVATE_KEY doivent être configurées ensemble.");
            }
            if (!crypto.configured()) throw new IllegalStateException("WEB_PUSH_STORAGE_KEY est requise avec les clés VAPID.");
            Security.addProvider(new BouncyCastleProvider());
            try {
                this.push = new PushService(publicKey, privateKey, subject);
                this.enabled = true;
            } catch (Exception e) {
                throw new IllegalStateException("Les clés VAPID Web Push sont invalides.", e);
            }
        }
    }

    @Override public Type type() { return Type.PUSH; }

    @Override
    @Transactional(readOnly = true)
    public boolean availableFor(java.util.UUID memberId) {
        return enabled && subscriptions.countByMemberId(memberId) > 0;
    }

    @Override
    @Transactional
    public void deliver(NotificationMessage message) {
        if (!enabled) throw new PermanentNotificationException("Les notifications push ne sont pas configurées.");
        List<WebPushSubscription> devices = subscriptions.findAllByMemberId(message.memberId());
        if (devices.isEmpty()) throw new PermanentNotificationException("Aucun appareil n'est abonné aux notifications.");
        String payload = "{\"title\":" + quote(message.title()) + ",\"body\":" + quote(message.body())
                + ",\"url\":\"/mon-espace\",\"tag\":" + quote(message.dedupeKey()) + "}";
        RuntimeException firstFailure = null;
        for (WebPushSubscription device : devices) {
            try {
                String endpoint = PushEndpointValidator.validate(crypto.decrypt(device.getEndpointCiphertext()));
                var response = push.send(new Notification(endpoint, crypto.decrypt(device.getP256dhCiphertext()),
                        crypto.decrypt(device.getAuthSecretCiphertext()),
                        payload.getBytes(java.nio.charset.StandardCharsets.UTF_8), 300));
                int status = response.getStatusLine().getStatusCode();
                EntityUtils.consume(response.getEntity());
                if (status == 404 || status == 410) {
                    subscriptions.delete(device);
                } else if (status < 200 || status >= 300) {
                    RuntimeException failure = status >= 500 || status == 429
                            ? new IllegalStateException("Fournisseur Web Push temporairement indisponible.")
                            : new PermanentNotificationException("Fournisseur Web Push a refusé la notification.");
                    if (firstFailure == null) firstFailure = failure;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Envoi Web Push interrompu.", e);
            } catch (PermanentNotificationException e) {
                throw e;
            } catch (Exception e) {
                if (firstFailure == null) firstFailure = new IllegalStateException("Échec temporaire d'envoi Web Push.", e);
            }
        }
        if (firstFailure != null) throw firstFailure;
    }

    private static String quote(String value) {
        StringBuilder result = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> result.append("\\\"");
                case '\\' -> result.append("\\\\");
                case '\b' -> result.append("\\b");
                case '\f' -> result.append("\\f");
                case '\n' -> result.append("\\n");
                case '\r' -> result.append("\\r");
                case '\t' -> result.append("\\t");
                default -> { if (c < 0x20) result.append(String.format("\\u%04x", (int) c)); else result.append(c); }
            }
        }
        return result.append('"').toString();
    }
}
