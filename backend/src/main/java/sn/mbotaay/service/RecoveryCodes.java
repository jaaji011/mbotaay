package sn.mbotaay.service;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Codes de secours (si le téléphone est perdu) : 8 codes de 10 caractères, affichés une seule fois, utilisables une fois. */
public final class RecoveryCodes {

    public static final int COUNT = 8;
    private static final String ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";   // sans i, l, o, 0, 1 (confusions)
    private static final SecureRandom RANDOM = new SecureRandom();

    private RecoveryCodes() {}

    /** Ex. « k7tq2-xm39z » (5 + 5 caractères, ≈ 50 bits d'entropie). */
    public static List<String> generate() {
        List<String> codes = new ArrayList<>();
        for (int i = 0; i < COUNT; i++) {
            StringBuilder sb = new StringBuilder();
            for (int j = 0; j < 10; j++) {
                if (j == 5) {
                    sb.append('-');
                }
                sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
            }
            codes.add(sb.toString());
        }
        return codes;
    }

    /** Empreintes -> texte stocké (séparées par des virgules). */
    public static String join(List<String> fingerprints) {
        return String.join(",", fingerprints);
    }

    public static List<String> split(String stored) {
        return stored == null || stored.isBlank() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(stored.split(",")));
    }

    /** Ressemble à un code de secours (et non à un code à 6 chiffres) ? */
    public static boolean looksLikeRecoveryCode(String input) {
        String n = input == null ? "" : input.replace("-", "").replace(" ", "").toLowerCase();
        return n.length() == 10 && n.chars().allMatch(c -> ALPHABET.indexOf(c) >= 0);
    }

    /** Un jeu de codes ne contient pas de doublon (sécurité de la génération). */
    static boolean distinct(List<String> codes) {
        Set<String> s = new LinkedHashSet<>(codes);
        return s.size() == codes.size();
    }
}
