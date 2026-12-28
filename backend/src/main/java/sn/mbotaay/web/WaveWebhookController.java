package sn.mbotaay.web;

import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import sn.mbotaay.service.WaveWebhookService;
import sn.mbotaay.service.WaveWebhookVerifier;
import sn.mbotaay.tenant.TenantContext;

/** Webhook Wave : vérifie HMAC avant d'activer le contexte plateforme et de traiter le paiement. */
@RestController
@RequestMapping("/api/v1/webhooks/wave")
public class WaveWebhookController {

    private final WaveWebhookVerifier verifier;
    private final WaveWebhookService webhooks;

    public WaveWebhookController(WaveWebhookVerifier verifier, WaveWebhookService webhooks) {
        this.verifier = verifier;
        this.webhooks = webhooks;
    }

    @PostMapping
    public ResponseEntity<Void> receive(@RequestBody byte[] rawBytes,
                                        @RequestHeader(value = "Wave-Signature", required = false) String signature) {
        if (rawBytes.length > 65_536) return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).build();
        String body = new String(rawBytes, StandardCharsets.UTF_8);
        if (!verifier.verify(body, signature)) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        TenantContext.set(null, true);
        try {
            webhooks.accept(body);
            return ResponseEntity.noContent().build();
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        } finally {
            TenantContext.clear();
        }
    }
}
