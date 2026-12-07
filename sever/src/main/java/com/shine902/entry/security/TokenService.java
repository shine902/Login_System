package com.shine902.entry.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shine902.entry.common.ApiException;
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
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 轻量 JWT（HS256）签发与校验，避免额外依赖。
 */
@Component
public class TokenService {

    private static final Logger log = LoggerFactory.getLogger(TokenService.class);
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final SecretKeySpec secretKey;
    private final Duration ttl;

    @Autowired
    public TokenService(AppProperties properties, Environment environment) {
        boolean demo = SecretValidation.isDemoProfile(environment);
        String secret = SecretValidation.requireSecret(
                properties.getAuth().getJwtSecret(), "APP_JWT_SECRET", "app.auth.jwt-secret", demo);
        if (demo && SecretValidation.DEMO_JWT_SECRET.equals(secret)) {
            log.warn("当前为 demo 模式，登录令牌签名使用内置示例密钥，严禁用于生产环境");
        }
        this.secretKey = new SecretKeySpec(sha256(secret), "HmacSHA256");
        this.ttl = properties.getAuth().getTokenTtl();
    }

    public TokenService(AppProperties properties) {
        this(properties, null);
    }

    public record IssuedToken(String token, long expiresInSeconds) {
    }

    public record TokenPayload(long adminId, String username, String displayName, int tokenVersion, long expiresAt) {
    }

    public IssuedToken issue(long adminId, String username, String displayName) {
        return issue(adminId, username, displayName, 0);
    }

    public IssuedToken issue(long adminId, String username, String displayName, int tokenVersion) {
        long now = Instant.now().getEpochSecond();
        long exp = now + ttl.getSeconds();

        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", "HS256");
        header.put("typ", "JWT");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("uid", adminId);
        payload.put("sub", username);
        payload.put("name", displayName);
        payload.put("ver", tokenVersion);
        payload.put("iat", now);
        payload.put("exp", exp);

        try {
            String headerPart = URL_ENCODER.encodeToString(objectMapper.writeValueAsBytes(header));
            String payloadPart = URL_ENCODER.encodeToString(objectMapper.writeValueAsBytes(payload));
            String signature = sign(headerPart + "." + payloadPart);
            return new IssuedToken(headerPart + "." + payloadPart + "." + signature, ttl.getSeconds());
        } catch (Exception ex) {
            throw ApiException.internal("登录令牌生成失败");
        }
    }

    public TokenPayload parse(String token) {
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            throw ApiException.unauthorized("登录已失效，请重新登录");
        }
        byte[] expected = sign(parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII);
        byte[] actual = parts[2].getBytes(StandardCharsets.US_ASCII);
        if (!MessageDigest.isEqual(expected, actual)) {
            throw ApiException.unauthorized("登录已失效，请重新登录");
        }
        try {
            Map<?, ?> payload = objectMapper.readValue(URL_DECODER.decode(parts[1]), Map.class);
            long exp = ((Number) payload.get("exp")).longValue();
            if (Instant.now().getEpochSecond() >= exp) {
                throw ApiException.unauthorized("登录已过期，请重新登录");
            }
            long uid = ((Number) payload.get("uid")).longValue();
            Object rawVer = payload.get("ver");
            if (!(rawVer instanceof Number verNum)) {
                throw ApiException.unauthorized("登录已失效，请重新登录");
            }
            int tokenVersion = verNum.intValue();
            String username = String.valueOf(payload.get("sub"));
            String name = payload.get("name") == null ? username : String.valueOf(payload.get("name"));
            return new TokenPayload(uid, username, name, tokenVersion, exp);
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw ApiException.unauthorized("登录已失效，请重新登录");
        }
    }

    private String sign(String content) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(secretKey);
            return URL_ENCODER.encodeToString(mac.doFinal(content.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw ApiException.internal("登录令牌签名失败");
        }
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException("无法初始化令牌密钥", ex);
        }
    }
}
