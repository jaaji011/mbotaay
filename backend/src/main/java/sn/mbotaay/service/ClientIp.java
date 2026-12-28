package sn.mbotaay.service;

/** Adresse IP du client. Derrière notre proxy nginx, l'adresse réelle est dans X-Forwarded-For (que nginx ÉCRASE, il ne la complète pas). */
public final class ClientIp {

    private ClientIp() {}

    /**
     * trustProxy = faux : on utilise l'adresse de la connexion (accès direct).
     * trustProxy = vrai : on prend la DERNIÈRE valeur de X-Forwarded-For, celle que NOTRE proxy a écrite ;
     * les valeurs placées avant par le client ne sont jamais crues (anti-usurpation).
     */
    public static String resolve(String remoteAddr, String forwardedFor, boolean trustProxy) {
        String fallback = remoteAddr == null || remoteAddr.isBlank() ? "inconnue" : remoteAddr.trim();
        if (!trustProxy || forwardedFor == null || forwardedFor.isBlank()) {
            return fallback;
        }
        String[] parts = forwardedFor.split(",");
        String last = parts[parts.length - 1].trim();
        return last.isEmpty() || last.length() > 45 ? fallback : last;
    }
}
