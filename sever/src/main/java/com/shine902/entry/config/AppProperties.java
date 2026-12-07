package com.shine902.entry.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private final Crypto crypto = new Crypto();
    private final Auth auth = new Auth();
    private final Cors cors = new Cors();
    private final Admin admin = new Admin();
    private final Ocr ocr = new Ocr();
    private final Network network = new Network();

    public Crypto getCrypto() {
        return crypto;
    }

    public Auth getAuth() {
        return auth;
    }

    public Cors getCors() {
        return cors;
    }

    public Admin getAdmin() {
        return admin;
    }

    public Ocr getOcr() {
        return ocr;
    }

    public Network getNetwork() {
        return network;
    }

    public static class Network {
        /** 可信反向代理（IP 或 CIDR，逗号分隔），只有来自这些地址的请求才读取 X-Forwarded-For。 */
        private String trustedProxies = "127.0.0.1,::1";

        public String getTrustedProxies() {
            return trustedProxies;
        }

        public void setTrustedProxies(String trustedProxies) {
            this.trustedProxies = trustedProxies;
        }
    }

    public static class Crypto {
        private String key = "";
        private String indexKey = "";

        public String getKey() {
            return key;
        }

        public void setKey(String key) {
            this.key = key;
        }

        public String getIndexKey() {
            return indexKey;
        }

        public void setIndexKey(String indexKey) {
            this.indexKey = indexKey;
        }
    }

    public static class Auth {
        private String jwtSecret = "";
        private Duration tokenTtl = Duration.ofHours(2);
        private int maxFailedAttempts = 5;
        private Duration lockDuration = Duration.ofMinutes(15);

        public String getJwtSecret() {
            return jwtSecret;
        }

        public void setJwtSecret(String jwtSecret) {
            this.jwtSecret = jwtSecret;
        }

        public Duration getTokenTtl() {
            return tokenTtl;
        }

        public void setTokenTtl(Duration tokenTtl) {
            this.tokenTtl = tokenTtl;
        }

        public int getMaxFailedAttempts() {
            return maxFailedAttempts;
        }

        public void setMaxFailedAttempts(int maxFailedAttempts) {
            this.maxFailedAttempts = maxFailedAttempts;
        }

        public Duration getLockDuration() {
            return lockDuration;
        }

        public void setLockDuration(Duration lockDuration) {
            this.lockDuration = lockDuration;
        }
    }

    public static class Cors {
        private String allowedOrigins = "http://localhost:5173,http://127.0.0.1:5173";

        public String getAllowedOrigins() {
            return allowedOrigins;
        }

        public void setAllowedOrigins(String allowedOrigins) {
            this.allowedOrigins = allowedOrigins;
        }
    }

    public static class Admin {
        private String username = "admin";
        private String password = "";
        private String displayName = "管理员";

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }

        public String getDisplayName() {
            return displayName;
        }

        public void setDisplayName(String displayName) {
            this.displayName = displayName;
        }
    }

    public static class Ocr {
        private String provider = "none";
        private String mockName = "张三";
        private String mockIdCardNo = "110101199001011234";

        public String getProvider() {
            return provider;
        }

        public void setProvider(String provider) {
            this.provider = provider;
        }

        public String getMockName() {
            return mockName;
        }

        public void setMockName(String mockName) {
            this.mockName = mockName;
        }

        public String getMockIdCardNo() {
            return mockIdCardNo;
        }

        public void setMockIdCardNo(String mockIdCardNo) {
            this.mockIdCardNo = mockIdCardNo;
        }
    }
}
