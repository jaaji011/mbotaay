package sn.mbotaay.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Chiffrement AES-256-GCM des secrets TOTP (un IV aléatoire par chiffrement, authentifié : toute altération est détectée),
 * et empreintes HMAC-SHA256 des codes de secours. La clé vient de la configuration, jamais de la base.
 */
public final class SecretCipher {

    private static final SecureRandom RANDOM = new SecureRandom();
    private final SecretKeySpec aesKey;
    private final SecretKeySpec macKey;

    /** Dérive deux clés indépendantes (chiffrement, empreintes) à partir du secret de configuration. */
    public SecretCipher(String keyMaterial) {
        if (keyMaterial == null || keyMaterial.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("Clé de chiffrement TOTP manquante ou trop courte (32 octets minimum).");
        }
        this.aesKey = new SecretKeySpec(derive("aes|" + keyMaterial), "AES");
        this.macKey = new SecretKeySpec(derive("mac|" + keyMaterial), "HmacSHA256");
    }

    public String encrypt(String plain) {
        try {
            byte[] iv = new byte[12];
            RANDOM.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, aesKey, new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] all = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, all, 0, iv.length);
            System.arraycopy(ct, 0, all, iv.length, ct.length);
            return Base64.getEncoder().encodeToString(all);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** @throws IllegalStateException si le texte a été altéré ou chiffré avec une autre clé */
    public String decrypt(String encoded) {
        try {
            byte[] all = Base64.getDecoder().decode(encoded);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, aesKey, new GCMParameterSpec(128, all, 0, 12));
            return new String(c.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("Secret illisible : clé de chiffrement différente ou donnée altérée", e);
        }
    }

    /** Empreinte d'un code de secours (insensible à la casse et aux tirets). Seule cette forme est stockée. */
    public String fingerprint(String recoveryCode) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(macKey);
            String norm = recoveryCode.replace("-", "").replace(" ", "").toLowerCase();
            return java.util.HexFormat.of().formatHex(mac.doFinal(norm.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] derive(String s) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
