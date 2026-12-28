package sn.mbotaay.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import sn.mbotaay.service.Exceptions.RateLimitUnavailableException;

class AuthThrottleTest {

    @Test
    void refusesSensitiveRequestWhenRateStoreIsUnavailable() {
        RateStore store = mock(RateStore.class);
        when(store.retryAfter(AuthThrottle.LOGIN_IP, "192.0.2.10", 30, 900))
                .thenThrow(new DataAccessResourceFailureException("database unavailable"));
        AuthThrottle throttle = new AuthThrottle(store, true, false, 30, 5, 5, 20, 10, 5);

        assertThatThrownBy(() -> throttle.checkLogin("192.0.2.10", "admin@example.sn"))
                .isInstanceOf(RateLimitUnavailableException.class);
    }
}
