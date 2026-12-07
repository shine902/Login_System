package com.shine902.entry.crypto;

import com.shine902.entry.common.ApiException;
import com.shine902.entry.config.AppProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FieldCipherTest {

    private FieldCipher cipher() {
        AppProperties properties = new AppProperties();
        properties.getCrypto().setKey("unit-test-key-for-field-cipher");
        properties.getCrypto().setIndexKey("unit-test-key-for-blind-index");
        return new FieldCipher(properties);
    }

    @Test
    void encryptsAndDecrypts() {
        FieldCipher cipher = cipher();
        String plain = "11010519491231002X";
        String encrypted = cipher.encrypt(plain);

        assertThat(encrypted).isNotEqualTo(plain);
        assertThat(cipher.decrypt(encrypted)).isEqualTo(plain);
    }

    @Test
    void producesDifferentCipherTextForSameValue() {
        FieldCipher cipher = cipher();
        assertThat(cipher.encrypt("11010519491231002X"))
                .isNotEqualTo(cipher.encrypt("11010519491231002X"));
    }

    @Test
    void rejectsTamperedCipherText() {
        FieldCipher cipher = cipher();
        String encrypted = cipher.encrypt("11010519491231002X");
        String tampered = encrypted.substring(0, encrypted.length() - 2) + "AA";

        assertThatThrownBy(() -> cipher.decrypt(tampered)).isInstanceOf(ApiException.class);
    }

    @Test
    void blindIndexIsStableAndKeyed() {
        AppProperties properties = new AppProperties();
        properties.getCrypto().setIndexKey("unit-test-index-key-a");
        BlindIndexer first = new BlindIndexer(properties);
        BlindIndexer second = new BlindIndexer(properties);

        assertThat(first.index("11010519491231002X"))
                .isEqualTo(second.index("11010519491231002X"))
                .hasSize(64);
    }
}
