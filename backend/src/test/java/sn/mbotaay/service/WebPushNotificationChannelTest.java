package sn.mbotaay.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.security.KeyPairGenerator;
import java.security.Security;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import nl.martijndwars.webpush.Utils;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.junit.jupiter.api.Test;
import sn.mbotaay.repo.WebPushSubscriptionRepository;

class WebPushNotificationChannelTest {
    @Test
    void acceptsGeneratedVapidKeyPair() throws Exception {
        Security.addProvider(new BouncyCastleProvider());
        KeyPairGenerator generator = KeyPairGenerator.getInstance("ECDH", "BC");
        generator.initialize(new ECGenParameterSpec("prime256v1"));
        var keyPair = generator.generateKeyPair();
        String publicKey = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(Utils.encode((org.bouncycastle.jce.interfaces.ECPublicKey) keyPair.getPublic()));
        String privateKey = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(Utils.encode((org.bouncycastle.jce.interfaces.ECPrivateKey) keyPair.getPrivate()));

        var channel = new WebPushNotificationChannel(mock(WebPushSubscriptionRepository.class),
                new WebPushSubscriptionCrypto(Base64.getEncoder().encodeToString(new byte[32])),
                publicKey, privateKey, "mailto:test@example.sn");

        assertThat(channel.type()).isEqualTo(NotificationChannel.Type.PUSH);
    }
}
