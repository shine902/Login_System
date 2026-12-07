package com.shine902.entry.crypto;

import com.shine902.entry.config.AppProperties;
import com.shine902.entry.config.SecretValidation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * 身份证号盲索引：HMAC-SHA256，支持密文状态下的精确匹配检索。
 */
@Component
public class BlindIndexer {

    private static final Logger log = LoggerFactory.getLogger(BlindIndexer.class);

    private final SecretKeySpec key;

    @Autowired
    public BlindIndexer(AppProperties properties, Environment environment) {
        boolean demo = SecretValidation.isDemoProfile(environment);
        String rawIndexKey = properties.getCrypto().getIndexKey();
        String material;
        if (rawIndexKey != null && !rawIndexKey.isBlank()) {
            material = SecretValidation.requireSecret(
                    rawIndexKey, "APP_CRYPTO_INDEX_KEY", "app.crypto.index-key", demo);
            if (demo && SecretValidation.DEMO_INDEX_KEY.equals(material)) {
                log.warn("当前为 demo 模式，盲索引使用内置示例密钥，严禁用于生产环境");
            }
        } else {
            material = SecretValidation.requireSecret(
                    properties.getCrypto().getKey(), "APP_CRYPTO_KEY", "app.crypto.key", demo);
            log.warn("未单独配置 APP_CRYPTO_INDEX_KEY，当前从 APP_CRYPTO_KEY 派生盲索引密钥；生产环境建议配置独立密钥");
        }
        this.key = new SecretKeySpec(sha256(material), "HmacSHA256");
    }

    public BlindIndexer(AppProperties properties) {
        this(properties, null);
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException("无法初始化盲索引密钥", ex);
        }
    }

    public String index(String rawValue) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            byte[] digest = mac.doFinal(rawValue.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("无法计算盲索引", ex);
        }
    }
}
