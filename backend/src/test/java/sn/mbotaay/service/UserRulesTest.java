package sn.mbotaay.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import sn.mbotaay.service.Exceptions.BusinessRuleException;

class UserRulesTest {
    @Test
    void bcryptPasswordLimitIsMeasuredInUtf8Bytes() {
        assertThatCode(() -> UserRules.validateNewPassword(null, "a".repeat(72))).doesNotThrowAnyException();
        assertThatThrownBy(() -> UserRules.validateNewPassword(null, "a".repeat(73)))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> UserRules.validateNewPassword(null, "é".repeat(37)))
                .isInstanceOf(BusinessRuleException.class);
        assertThatCode(() -> UserRules.validateNewPassword(null, "é".repeat(36))).doesNotThrowAnyException();
    }
}