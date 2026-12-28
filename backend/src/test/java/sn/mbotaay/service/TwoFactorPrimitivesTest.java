package sn.mbotaay.service;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;

class TwoFactorPrimitivesTest {

    private static final String SECRET = Totp.base32Encode("12345678901234567890".getBytes());

    @Test
    void rfc6238TestVectors() {
        long[] times = {59L, 1111111109L, 1111111111L, 1234567890L, 2000000000L, 20000000000L};
        String[] expected8 = {"94287082", "07081804", "14050471", "89005924", "69279037", "65353130"};
        for (int i = 0; i < times.length; i++) {
            assertThat(Totp.code(SECRET, Totp.stepAt(times[i]))).isEqualTo(expected8[i].substring(2));
        }
    }

    @Test
    void verifyToleratesOneStepAndRefusesReplay() {
        long now = 1_700_000_000L;
        long step = Totp.stepAt(now);
        assertThat(Totp.verify(SECRET, Totp.code(SECRET, step), now, 0)).isEqualTo(step);
        assertThat(Totp.verify(SECRET, Totp.code(SECRET, step - 1), now, 0)).isEqualTo(step - 1);
        assertThat(Totp.verify(SECRET, Totp.code(SECRET, step + 1), now, 0)).isEqualTo(step + 1);
        assertThat(Totp.verify(SECRET, Totp.code(SECRET, step - 2), now, 0)).isEqualTo(-1);
        assertThat(Totp.verify(SECRET, Totp.code(SECRET, step), now, step)).isEqualTo(-1);   // rejeu
        assertThat(Totp.verify(SECRET, "abcdef", now, 0)).isEqualTo(-1);
        assertThat(Totp.verify(SECRET, null, now, 0)).isEqualTo(-1);
    }

    @Test
    void slidingWindowLimiter() {
        SlidingWindowLimiter l = new SlidingWindowLimiter(3, 60);
        l.record("ip", 0);
        l.record("ip", 10);
        l.record("ip", 20);
        assertThat(l.isBlocked("ip", 21)).isTrue();
        assertThat(l.retryAfterSeconds("ip", 21)).isEqualTo(39);
        assertThat(l.isBlocked("autre", 21)).isFalse();
        assertThat(l.isBlocked("ip", 60)).isFalse();
        l.record("ip", 61);
        l.clear("ip");
        assertThat(l.isBlocked("ip", 62)).isFalse();
    }

    @Test
    void clientIpIgnoresSpoofedForwardedValues() {
        assertThat(ClientIp.resolve("10.0.0.5", "1.1.1.1, 203.0.113.7", true)).isEqualTo("203.0.113.7");
        assertThat(ClientIp.resolve("10.0.0.5", "1.1.1.1", false)).isEqualTo("10.0.0.5");
        assertThat(ClientIp.resolve(null, null, false)).isEqualTo("inconnue");
    }
}
