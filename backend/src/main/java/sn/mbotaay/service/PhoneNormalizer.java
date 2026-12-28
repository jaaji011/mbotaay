package sn.mbotaay.service;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Normalisation des numéros de téléphone saisis ou importés (Sénégal : 9 chiffres, indicatif +221).
 * Classe pure (aucune dépendance) : facile à tester.
 */
public final class PhoneNormalizer {

    private PhoneNormalizer() {}

    /** @return le numéro nettoyé ("77 123 45 67" → "771234567", "00221771234567" → "+221771234567"), ou null s'il est invalide */
    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim().replaceAll("[\\s.\\-()]", "");
        if (s.startsWith("00")) {
            s = "+" + s.substring(2);
        }
        if (!s.matches("^\\+?[0-9]{8,15}$")) {
            return null;
        }
        // 221XXXXXXXXX écrit sans le « + »
        if (!s.startsWith("+") && s.length() == 12 && s.startsWith("221")) {
            s = "+" + s;
        }
        return s;
    }

    /** Convertit un numéro saisi au Sénégal ou en format international en E.164 pour login et WhatsApp. */
    public static String e164(String raw, String defaultCountryCode) {
        String normalized = normalize(raw);
        if (normalized == null) return null;
        if (normalized.startsWith("+")) return normalized;
        if (normalized.length() == 9 && "221".equals(defaultCountryCode)) return "+221" + normalized;
        if (normalized.length() == 12 && normalized.startsWith("221")) return "+" + normalized;
        return "+" + normalized;
    }

    /** Clé de comparaison : un même numéro écrit avec ou sans indicatif donne la même clé. */
    public static String key(String normalized) {
        String digits = normalized.replace("+", "");
        if (digits.length() == 12 && digits.startsWith("221")) {
            return digits.substring(3);
        }
        return digits;
    }

    /** Toutes les écritures possibles d'un même numéro, pour la recherche en base. */
    public static Set<String> variants(String normalized) {
        Set<String> out = new LinkedHashSet<>();
        String key = key(normalized);
        out.add(normalized);
        out.add(key);
        if (key.length() == 9) {
            out.add("+221" + key);
        }
        return out;
    }
}
