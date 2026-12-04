package com.shine902.entry.crypto;

import com.shine902.entry.common.ApiException;
import com.shine902.entry.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 字段级 AES-256-GCM 加解密，密文格式：Base64(iv(12) + ciphertext + tag)。
 */
@Component
public class FieldCipher {

    private static final Logger log = LoggerFactory.getLogger(FieldCipher.class);
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final String DEV_FALLBACK = "entry-server-local-development-key";

    private final SecureRandom random = new SecureRandom();
    private final SecretKeySpec key;

    public FieldCipher(AppProperties properties) {
        this.key = new SecretKeySpec(resolveKey(properties.getCrypto().getKey(), "crypto.key"), "AES");
    }

    private static byte[] resolveKey(String material, String name) {
        if (material != null && !material.isBlank()) {
            byte[] decoded = tryBase64(material.trim());
            if (decoded != null && (decoded.length == 16 || decoded.length == 24 || decoded.length == 32)) {
                return decoded;
            }
            return sha256(material.trim());
        }
        log.warn("未配置 app.{}，当前使用内置开发密钥；生产环境务必通过环境变量配置独立密钥", name);
        return sha256(DEV_FALLBACK);
    }

    private static byte[] tryBase64(String value) {
        try {
            return Base64.getDecoder().decode(value);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException("无法初始化加密密钥", ex);
        }
    }

    public String encrypt(String plainText) {
        try {
            byte[] iv = new byte[IV_LENGTH];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            byte[] payload = ByteBuffer.allocate(iv.length + encrypted.length)
                    .put(iv)
                    .put(encrypted)
                    .array();
            return Base64.getEncoder().encodeToString(payload);
        } catch (Exception ex) {
            throw ApiException.internal("身份信息加密失败");
        }
    }

    public String decrypt(String cipherText) {
        try {
            byte[] payload = Base64.getDecoder().decode(cipherText);
            ByteBuffer buffer = ByteBuffer.wrap(payload);
            byte[] iv = new byte[IV_LENGTH];
            buffer.get(iv);
            byte[] encrypted = new byte[buffer.remaining()];
            buffer.get(encrypted);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            log.error("身份信息解密失败，请检查加密密钥是否与写入时一致", ex);
            throw ApiException.internal("身份信息解密失败，请联系管理员检查加密密钥");
        }
    }
}
