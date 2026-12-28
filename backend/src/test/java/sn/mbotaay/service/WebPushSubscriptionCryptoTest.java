package sn.mbotaay.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;
import org.junit.jupiter.api.Test;

class WebPushSubscriptionCryptoTest {
    @Test
    void encryptsAndDecryptsSubscriptionMaterial() {
        String secret = Base64.getEncoder().encodeToString(new byte[32]);
        WebPushSubscriptionCrypto crypto = new WebPushSubscriptionCrypto(secret);
        String ciphertext = crypto.encrypt("https://fcm.googleapis.com/private-token");
        assertThat(crypto.configured()).isTrue();
        assertThat(ciphertext).doesNotContain("fcm.googleapis.com");
        assertThat(crypto.decrypt(ciphertext)).isEqualTo("https://fcm.googleapis.com/private-token");
        assertThat(crypto.encrypt("same plaintext")).isNotEqualTo(crypto.encrypt("same plaintext"));
    }

    @Test
    void requiresAnAes256KeyWhenConfigured() {
        assertThatThrownBy(() -> new WebPushSubscriptionCrypto(Base64.getEncoder().encodeToString(new byte[16])))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("WEB_PUSH_STORAGE_KEY");
    }
}
