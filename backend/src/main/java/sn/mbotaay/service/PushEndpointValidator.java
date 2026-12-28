package sn.mbotaay.service;

import java.net.URI;
import java.util.Locale;
import java.util.Set;
import sn.mbotaay.service.Exceptions.BusinessRuleException;

/** Restricts push destinations to known browser push providers to prevent server-side request forgery. */
public final class PushEndpointValidator {
    private static final Set<String> EXACT_HOSTS = Set.of(
            "fcm.googleapis.com", "fcmregistrations.googleapis.com",
            "updates.push.services.mozilla.com", "web.push.apple.com");

    private PushEndpointValidator() {}

    public static String validate(String endpoint) {
        try {
            URI uri = URI.create(endpoint);
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
            boolean windowsPush = host.endsWith(".notify.windows.com") && host.length() > ".notify.windows.com".length();
            boolean applePush = host.endsWith(".push.apple.com") && host.length() > ".push.apple.com".length();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getUserInfo() != null || uri.getFragment() != null
                    || uri.getPort() != -1 && uri.getPort() != 443 || !(EXACT_HOSTS.contains(host) || windowsPush || applePush)) {
                throw new IllegalArgumentException("Endpoint push non autorisé");
            }
            return uri.toASCIIString();
        } catch (RuntimeException e) {
            throw new BusinessRuleException("Le fournisseur de notifications de cet appareil n'est pas reconnu.");
        }
    }
}
