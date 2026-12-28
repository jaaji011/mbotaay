package sn.mbotaay.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class PublicUrlValidationTest {

    @Test
    void allowsLocalDevelopmentDefaults() {
        assertThatCode(() -> new PublicUrlValidation("http://localhost:8080", false, false, true, "database"))
                .doesNotThrowAnyException();
    }

    @Test
    void requiresSecureCookiesForPublicDeployment() {
        assertThatThrownBy(() -> new PublicUrlValidation("https://mbotaay.example", true, false, true, "database"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SECURE_COOKIES");
    }

    @Test
    void requiresRateLimitingForPublicDeployment() {
        assertThatThrownBy(() -> new PublicUrlValidation("https://mbotaay.example", true, true, false, "database"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RATE_LIMIT_ENABLED");
    }

    @Test
    void requiresSharedRateLimitStoreForPublicDeployment() {
        assertThatThrownBy(() -> new PublicUrlValidation("https://mbotaay.example", true, true, true, "memory"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RATE_LIMIT_STORE");
    }
}
