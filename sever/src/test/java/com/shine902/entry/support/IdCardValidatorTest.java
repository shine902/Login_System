package com.shine902.entry.support;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class IdCardValidatorTest {

    @Test
    void acceptsValidEighteenDigitIdCard() {
        assertThat(IdCardValidator.isValid("11010519491231002X")).isTrue();
    }

    @Test
    void acceptsValidFifteenDigitIdCard() {
        assertThat(IdCardValidator.isValid("110105491231002")).isTrue();
    }

    @Test
    void rejectsWrongChecksum() {
        assertThat(IdCardValidator.isValid("110105194912310021")).isFalse();
    }

    @Test
    void rejectsImpossibleBirthday() {
        assertThat(IdCardValidator.isValid("11010519490231002X")).isFalse();
    }

    @Test
    void normalizesLowercaseAndSeparators() {
        assertThat(IdCardValidator.normalize(" 11010519491231002x ")).isEqualTo("11010519491231002X");
    }

    @Test
    void masksMiddleDigits() {
        assertThat(IdCardValidator.mask("11010519491231002X")).isEqualTo("110***********002X");
        assertThat(IdCardValidator.suffix("11010519491231002X")).isEqualTo("002X");
    }
}
