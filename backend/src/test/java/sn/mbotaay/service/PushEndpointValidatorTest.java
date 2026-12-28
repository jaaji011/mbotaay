package sn.mbotaay.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import sn.mbotaay.service.Exceptions.BusinessRuleException;

class PushEndpointValidatorTest {
    @Test
    void acceptsKnownPushServiceHttpsEndpoints() {
        assertThat(PushEndpointValidator.validate("https://fcm.googleapis.com/wp/endpoint-token"))
                .isEqualTo("https://fcm.googleapis.com/wp/endpoint-token");
        assertThat(PushEndpointValidator.validate("https://updates.push.services.mozilla.com/wpush/v2/token"))
                .startsWith("https://updates.push.services.mozilla.com/");
        assertThat(PushEndpointValidator.validate("https://region.web.push.apple.com/push/token"))
                .startsWith("https://region.web.push.apple.com/");
    }

    @Test
    void rejectsNonPushHostsAndPlainHttpToPreventSsrF() {
        assertThatThrownBy(() -> PushEndpointValidator.validate("http://127.0.0.1:8080/admin"))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> PushEndpointValidator.validate("https://example.com/collect"))
                .isInstanceOf(BusinessRuleException.class);
    }
}
