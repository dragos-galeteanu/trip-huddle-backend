package com.triphuddle.common.exception;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ExceptionsTest {

    @Test
    void eachCanBeRaisedWithOrWithoutAMessage() {
        assertThat(new ResourceNotFoundException()).hasMessage(null);
        assertThat(new InvalidFilterException()).hasMessage(null);
        assertThat(new BusinessRuleException("QUOTA_USED_UP", "used up")).isInstanceOf(IllegalStateException.class)
                .hasMessage("used up").extracting(BusinessRuleException::getCode).isEqualTo("QUOTA_USED_UP");
    }
}
