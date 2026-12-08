package sn.mbotaay.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import sn.mbotaay.service.Exceptions.BusinessRuleException;

/** Client serveur Wave Checkout. Les identifiants ne quittent jamais le backend. */
@Component
public class WaveCheckoutClient {

    private static final Logger log = LoggerFactory.getLogger(WaveCheckoutClient.class);
    private final RestClient client;
    private final boolean configuredEnabled;
    private final String apiKey;
    private final String webhookSecret;
    private final String publicUrl;

    public record Session(String id, String launchUrl, String checkoutStatus, String paymentStatus, Instant expiresAt) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record WaveSession(@JsonProperty("id") String id,
                               @JsonProperty("wave_launch_url") String launchUrl,
                               @JsonProperty("checkout_status") String checkoutStatus,
                               @JsonProperty("payment_status") String paymentStatus,
                               @JsonProperty("when_expires") Instant expiresAt) {}

    public WaveCheckoutClient(RestClient.Builder builder,
                              @Value("${app.wave.enabled:false}") boolean configuredEnabled,
                              @Value("${app.wave.api-key:}") String apiKey,
                              @Value("${app.wave.webhook-secret:}") String webhookSecret,
                              @Value("${app.public-url:http://localhost:8080}") String publicUrl) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.configuredEnabled = configuredEnabled;
        this.webhookSecret = webhookSecret == null ? "" : webhookSecret.trim();
        this.publicUrl = publicUrl == null ? "" : publicUrl.trim().replaceAll("/+$", "");
        var requestFactory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5)).build());
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        this.client = builder.baseUrl("https://api.wave.com").requestFactory(requestFactory).build();
    }

    public boolean enabled() {
        try {
            return configuredEnabled && !apiKey.isBlank() && !webhookSecret.isBlank()
                    && "https".equalsIgnoreCase(URI.create(publicUrl).getScheme());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public Session create(long amountXof, String clientReference) {
        requireEnabled();
        if (amountXof < 1) throw new BusinessRuleException("Le montant de la facture doit être supérieur à zéro.");
        WaveSession response;
        try {
            response = client.post().uri("/v1/checkout/sessions")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("amount", Long.toString(amountXof), "currency", "XOF",
                            "client_reference", clientReference,
                            "success_url", publicUrl + "/?subscription_payment=success",
                            "error_url", publicUrl + "/?subscription_payment=failed"))
                    .retrieve().body(WaveSession.class);
        } catch (RestClientException e) {
            log.warn("Création du checkout Wave impossible : {}", e.getClass().getSimpleName());
            throw new BusinessRuleException("Le service Wave est momentanément indisponible. Réessayez plus tard.");
        }
        if (response == null || response.id() == null || response.launchUrl() == null) {
            throw new IllegalStateException("Réponse Wave Checkout incomplète.");
        }
        return new Session(response.id(), response.launchUrl(), response.checkoutStatus(), response.paymentStatus(),
                response.expiresAt() == null ? Instant.now().plus(Duration.ofMinutes(30)) : response.expiresAt());
    }

    public Session retrieve(String sessionId) {
        requireEnabled();
        try {
            WaveSession response = client.get().uri("/v1/checkout/sessions/{id}", sessionId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                    .retrieve().body(WaveSession.class);
            if (response == null || response.id() == null || response.launchUrl() == null) {
                throw new IllegalStateException("Réponse Wave Checkout incomplète.");
            }
            return new Session(response.id(), response.launchUrl(), response.checkoutStatus(), response.paymentStatus(),
                    response.expiresAt() == null ? Instant.now().plus(Duration.ofMinutes(30)) : response.expiresAt());
        } catch (RestClientException e) {
            log.warn("Lecture du checkout Wave impossible : {}", e.getClass().getSimpleName());
            throw new BusinessRuleException("Impossible de vérifier le checkout Wave. Réessayez plus tard.");
        }
    }

    public boolean webhookConfigured() { return !webhookSecret.isBlank(); }

    String webhookSecret() { return webhookSecret; }

    private void requireEnabled() {
        if (!enabled()) throw new BusinessRuleException("Le paiement Wave n'est pas configuré pour cet environnement.");
    }
}
