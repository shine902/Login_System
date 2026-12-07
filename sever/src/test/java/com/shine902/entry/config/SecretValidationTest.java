package com.shine902.entry.config;

import com.shine902.entry.crypto.BlindIndexer;
import com.shine902.entry.crypto.FieldCipher;
import com.shine902.entry.security.TokenService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 核心密钥 fail-fast 校验测试：确保生产环境漏配、过短或误用示例密钥时拒绝启动，
 * 同时保证 demo 模式可正常使用内置示例密钥。
 */
class SecretValidationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(SecurityBeansConfig.class);

    @Configuration
    @EnableConfigurationProperties(AppProperties.class)
    static class SecurityBeansConfig {
    }

    @Test
    void fieldCipherFailsFastWhenKeyMissing() {
        AppProperties properties = new AppProperties();
        assertThatThrownBy(() -> new FieldCipher(properties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_CRYPTO_KEY");
    }

    @Test
    void fieldCipherFailsFastWhenKeyTooShort() {
        AppProperties properties = new AppProperties();
        properties.getCrypto().setKey("too-short");
        assertThatThrownBy(() -> new FieldCipher(properties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("16");
    }

    @Test
    void blindIndexerFailsFastWhenBothKeysMissing() {
        AppProperties properties = new AppProperties();
        assertThatThrownBy(() -> new BlindIndexer(properties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_CRYPTO_KEY");
    }

    @Test
    void blindIndexerFallsBackToCryptoKeyWhenIndexKeyBlank() {
        AppProperties properties = new AppProperties();
        properties.getCrypto().setKey("strong-production-crypto-key-001");
        BlindIndexer indexer = new BlindIndexer(properties);

        assertThat(indexer.index("11010519491231002X")).hasSize(64);
    }

    @Test
    void tokenServiceFailsFastWhenJwtSecretMissing() {
        AppProperties properties = new AppProperties();
        assertThatThrownBy(() -> new TokenService(properties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_JWT_SECRET");
    }

    @Test
    void rejectsDemoPlaceholdersOutsideDemoProfile() {
        MockEnvironment prodEnv = new MockEnvironment();

        AppProperties cryptoProps = new AppProperties();
        cryptoProps.getCrypto().setKey(SecretValidation.DEMO_CRYPTO_KEY);
        assertThatThrownBy(() -> new FieldCipher(cryptoProps, prodEnv))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("非 demo 环境");

        AppProperties indexProps = new AppProperties();
        indexProps.getCrypto().setIndexKey(SecretValidation.DEMO_INDEX_KEY);
        assertThatThrownBy(() -> new BlindIndexer(indexProps, prodEnv))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("非 demo 环境");

        AppProperties jwtProps = new AppProperties();
        jwtProps.getAuth().setJwtSecret(SecretValidation.DEMO_JWT_SECRET);
        assertThatThrownBy(() -> new TokenService(jwtProps, prodEnv))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("非 demo 环境");
    }

    @Test
    void allowsDemoPlaceholdersWhenDemoProfileIsActive() {
        MockEnvironment demoEnv = new MockEnvironment();
        demoEnv.setActiveProfiles("demo");

        AppProperties properties = new AppProperties();
        properties.getCrypto().setKey(SecretValidation.DEMO_CRYPTO_KEY);
        properties.getCrypto().setIndexKey(SecretValidation.DEMO_INDEX_KEY);
        properties.getAuth().setJwtSecret(SecretValidation.DEMO_JWT_SECRET);

        FieldCipher cipher = new FieldCipher(properties, demoEnv);
        BlindIndexer indexer = new BlindIndexer(properties, demoEnv);
        TokenService tokenService = new TokenService(properties, demoEnv);

        assertThat(cipher.decrypt(cipher.encrypt("11010519491231002X"))).isEqualTo("11010519491231002X");
        assertThat(indexer.index("11010519491231002X")).hasSize(64);
        assertThat(tokenService.issue(1L, "admin", "管理员").token()).isNotBlank();
    }

    @Test
    void springContextFailsFastWhenSecretsMissingInDefaultProfile() {
        contextRunner
                .withBean(FieldCipher.class)
                .withBean(BlindIndexer.class)
                .withBean(TokenService.class)
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasRootCauseInstanceOf(IllegalStateException.class);
                });
    }

    @Test
    void springContextStartsWhenValidSecretsConfigured() {
        contextRunner
                .withPropertyValues(
                        "app.crypto.key=prod-crypto-key-at-least-16-chars",
                        "app.crypto.index-key=prod-index-key-at-least-16-chars",
                        "app.auth.jwt-secret=prod-jwt-secret-at-least-16-chars"
                )
                .withBean(FieldCipher.class)
                .withBean(BlindIndexer.class)
                .withBean(TokenService.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(FieldCipher.class);
                    assertThat(context).hasSingleBean(BlindIndexer.class);
                    assertThat(context).hasSingleBean(TokenService.class);
                });
    }
}
