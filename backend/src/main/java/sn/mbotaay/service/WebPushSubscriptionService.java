package sn.mbotaay.service;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Base64;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.WebPushSubscription;
import sn.mbotaay.repo.MemberRepository;
import sn.mbotaay.repo.WebPushSubscriptionRepository;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.Exceptions.BusinessRuleException;
import sn.mbotaay.service.Exceptions.ConflictException;

@Service
public class WebPushSubscriptionService {
    public record PushConfiguration(boolean enabled, String publicKey) {}
    public record PushKeys(@NotBlank @Size(max = 128) String p256dh, @NotBlank @Size(max = 64) String auth) {}
    public record PushSubscriptionRequest(@NotBlank @Size(max = 2048) String endpoint, @NotNull PushKeys keys) {}
    public record RemovePushSubscriptionRequest(@NotBlank @Size(max = 2048) String endpoint) {}

    private static final int MAX_SUBSCRIPTIONS_PER_MEMBER = 5;
    private final MemberRepository members;
    private final WebPushSubscriptionRepository subscriptions;
    private final WebPushSubscriptionCrypto crypto;
    private final String publicKey;

    public WebPushSubscriptionService(MemberRepository members, WebPushSubscriptionRepository subscriptions,
                                      WebPushSubscriptionCrypto crypto,
                                      @Value("${app.notifications.web-push.public-key:}") String publicKey) {
        this.members = members;
        this.subscriptions = subscriptions;
        this.crypto = crypto;
        this.publicKey = publicKey;
    }

    public PushConfiguration configuration() {
        boolean enabled = !publicKey.isBlank() && crypto.configured();
        return new PushConfiguration(enabled, enabled ? publicKey : null);
    }

    @Transactional
    public void register(PushSubscriptionRequest request, AuthPrincipal actor) {
        var member = members.findByUserId(actor.userId())
                .orElseThrow(() -> new Exceptions.NotFoundException("Fiche membre introuvable"));
        String endpoint = PushEndpointValidator.validate(request.endpoint());
        if (!crypto.configured()) throw new BusinessRuleException("Le service de notification push n'est pas configuré.");
        validateKey(request.keys().p256dh(), 65, 128);
        validateKey(request.keys().auth(), 16, 64);

        String endpointHash = crypto.endpointHash(endpoint);
        var existing = subscriptions.findByOrganizationIdAndEndpointHash(actor.organizationId(), endpointHash);
        if (existing.isPresent()) {
            WebPushSubscription subscription = existing.get();
            if (!subscription.getMemberId().equals(member.getId())) {
                throw new ConflictException("Cet appareil est déjà associé à un autre compte.");
            }
            subscription.rotateKeys(crypto.encrypt(endpoint), crypto.encrypt(request.keys().p256dh()), crypto.encrypt(request.keys().auth()));
            return;
        }
        if (subscriptions.countByMemberId(member.getId()) >= MAX_SUBSCRIPTIONS_PER_MEMBER) {
            throw new BusinessRuleException("Limite de 5 appareils actifs atteinte. Désactivez un ancien appareil puis réessayez.");
        }
        subscriptions.save(new WebPushSubscription(member.getId(), endpointHash, crypto.encrypt(endpoint),
                crypto.encrypt(request.keys().p256dh()), crypto.encrypt(request.keys().auth())));
    }

    @Transactional
    public void remove(String rawEndpoint, AuthPrincipal actor) {
        var member = members.findByUserId(actor.userId())
                .orElseThrow(() -> new Exceptions.NotFoundException("Fiche membre introuvable"));
        String endpoint = PushEndpointValidator.validate(rawEndpoint);
        subscriptions.deleteByOrganizationIdAndMemberIdAndEndpointHash(actor.organizationId(), member.getId(), crypto.endpointHash(endpoint));
    }

    private static void validateKey(String key, int minBytes, int maxBytes) {
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(key);
            if (bytes.length < minBytes || bytes.length > maxBytes) throw new IllegalArgumentException();
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleException("Les clés de notification de cet appareil sont invalides.");
        }
    }
}
