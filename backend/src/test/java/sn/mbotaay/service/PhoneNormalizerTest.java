package sn.mbotaay.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PhoneNormalizerTest {

    @Test
    void cleansSeparators() {
        assertThat(PhoneNormalizer.normalize("77 123 45 67")).isEqualTo("771234567");
        assertThat(PhoneNormalizer.normalize("77.123.45.67")).isEqualTo("771234567");
        assertThat(PhoneNormalizer.normalize(" 77-123-45-67 ")).isEqualTo("771234567");
    }

    @Test
    void handlesCountryCode() {
        assertThat(PhoneNormalizer.normalize("00221771234567")).isEqualTo("+221771234567");
        assertThat(PhoneNormalizer.normalize("221771234567")).isEqualTo("+221771234567");
        assertThat(PhoneNormalizer.normalize("+221 77 123 45 67")).isEqualTo("+221771234567");
    }

    @Test
    void rejectsInvalid() {
        assertThat(PhoneNormalizer.normalize(null)).isNull();
        assertThat(PhoneNormalizer.normalize("")).isNull();
        assertThat(PhoneNormalizer.normalize("abc")).isNull();
        assertThat(PhoneNormalizer.normalize("1234")).isNull();
        assertThat(PhoneNormalizer.normalize("77 12 AB 67 89")).isNull();
    }

    @Test
    void sameNumberWithOrWithoutCountryCodeHasSameKey() {
        assertThat(PhoneNormalizer.key("771234567")).isEqualTo(PhoneNormalizer.key("+221771234567"));
        assertThat(PhoneNormalizer.variants("771234567")).contains("771234567", "+221771234567");
        assertThat(PhoneNormalizer.variants("+221771234567")).contains("771234567", "+221771234567");
    }
}
