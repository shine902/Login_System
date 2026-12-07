package com.shine902.entry.config;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

import java.util.Set;

/**
 * 核心密钥启动校验：非 demo 环境缺失、过短或误用内置示例密钥时直接拒绝启动（fail-fast）。
 */
public final class SecretValidation {

    public static final int MIN_LENGTH = 16;

    public static final String DEMO_CRYPTO_KEY = "entry-server-local-development-key";
    public static final String DEMO_INDEX_KEY = "entry-server-local-index-key";
    public static final String DEMO_JWT_SECRET = "entry-server-local-jwt-secret";

    private static final Set<String> DEMO_PLACEHOLDERS = Set.of(
            DEMO_CRYPTO_KEY,
            DEMO_INDEX_KEY,
            DEMO_JWT_SECRET
    );

    private SecretValidation() {
    }

    public static boolean isDemoProfile(Environment environment) {
        return environment != null && environment.acceptsProfiles(Profiles.of("demo"));
    }

    public static String requireSecret(String raw, String envName, String propertyName, boolean allowDemoPlaceholder) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalStateException(
                    "未配置 " + envName + "（" + propertyName + "），服务拒绝启动；"
                            + "请通过环境变量配置强密钥，本地体验请启用 --spring.profiles.active=demo");
        }
        if (trimmed.length() < MIN_LENGTH) {
            throw new IllegalStateException(
                    envName + "（" + propertyName + "）长度不能少于 " + MIN_LENGTH + " 个字符，服务拒绝启动");
        }
        if (!allowDemoPlaceholder && DEMO_PLACEHOLDERS.contains(trimmed)) {
            throw new IllegalStateException(
                    envName + "（" + propertyName + "）禁止在非 demo 环境使用内置示例密钥，请替换为独立强密钥");
        }
        return trimmed;
    }
}
