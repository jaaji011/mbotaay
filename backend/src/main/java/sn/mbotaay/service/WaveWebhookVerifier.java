package sn.mbotaay.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/** Vérifie la signature HMAC Wave sur le corps HTTP brut et limite les rejeux à cinq minutes. */
@Component
public class WaveWebhookVerifier {

    private final WaveCheckoutClient wave;

    public WaveWebhookVerifier(WaveCheckoutClient wave) { this.wave = wave; }

    public boolean verify(String rawBody, String header) {
        if (rawBody == null || header == null || !wave.webhookConfigured()) return false;
        String timestamp = null;
        java.util.List<String> signatures = new java.util.ArrayList<>();
        for (String part : header.split(",")) {
            String item = part.trim();
            if (item.startsWith("t=")) timestamp = item.substring(2);
            else if (item.startsWith("v1=")) signatures.add(item.substring(3));
        }
        if (timestamp == null || signatures.isEmpty() || !timestamp.matches("[0-9]{1,12}")) return false;
        long sentAt;
        try { sentAt = Long.parseLong(timestamp); }
        catch (NumberFormatException e) { return false; }
        long now = Instant.now().getEpochSecond();
        if (sentAt < now - 300 || sentAt > now + 30) return false;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(wave.webhookSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = mac.doFinal((timestamp + rawBody).getBytes(StandardCharsets.UTF_8));
            for (String signature : signatures) {
                try {
                    byte[] candidate = HexFormat.of().parseHex(signature);
                    if (MessageDigest.isEqual(expected, candidate)) return true;
                } catch (IllegalArgumentException ignored) { /* Signature mal formée : tenter la suivante. */ }
            }
            return false;
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 indisponible.", e);
        }
    }
}
