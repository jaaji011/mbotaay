package sn.mbotaay.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Encrypts push endpoints and authentication material before they reach PostgreSQL. */
@Component
public class WebPushSubscriptionCrypto {
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public WebPushSubscriptionCrypto(@Value("${app.notifications.web-push.storage-key:}") String encodedKey) {
        if (encodedKey == null || encodedKey.isBlank()) {
            this.key = null;
        } else {
            try {
                byte[] bytes = Base64.getDecoder().decode(encodedKey);
                if (bytes.length != 32) throw new IllegalArgumentException("must be 32 bytes");
                this.key = new SecretKeySpec(bytes, "AES");
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException("WEB_PUSH_STORAGE_KEY doit contenir une clé AES-256 encodée en Base64.", e);
            }
        }
    }

    public boolean configured() { return key != null; }

    public String encrypt(String plaintext) {
        requireKey();
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] result = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, result, 0, iv.length);
            System.arraycopy(encrypted, 0, result, iv.length, encrypted.length);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(result);
        } catch (Exception e) {
            throw new IllegalStateException("Impossible de chiffrer l'abonnement push.", e);
        }
    }

    public String decrypt(String ciphertext) {
        requireKey();
        try {
            byte[] data = Base64.getUrlDecoder().decode(ciphertext);
            if (data.length <= IV_BYTES) throw new IllegalArgumentException("Donnée chiffrée invalide");
            byte[] iv = java.util.Arrays.copyOfRange(data, 0, IV_BYTES);
            byte[] encrypted = java.util.Arrays.copyOfRange(data, IV_BYTES, data.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Impossible de lire un abonnement push chiffré.", e);
        }
    }

    public String endpointHash(String endpoint) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(endpoint.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            throw new IllegalStateException("Impossible de calculer l'empreinte de l'endpoint.", e);
        }
    }

    private void requireKey() {
        if (key == null) throw new IllegalStateException("WEB_PUSH_STORAGE_KEY n'est pas configurée.");
    }
}
