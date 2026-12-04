package com.shine902.entry.crypto;

import com.shine902.entry.config.AppProperties;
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

    private final SecretKeySpec key;

    public BlindIndexer(AppProperties properties) {
        String material = properties.getCrypto().getIndexKey();
        if (material == null || material.isBlank()) {
            material = properties.getCrypto().getKey();
        }
        if (material == null || material.isBlank()) {
            material = "entry-server-local-index-key";
        }
        this.key = new SecretKeySpec(sha256(material), "HmacSHA256");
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
