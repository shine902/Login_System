package com.shine902.entry.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shine902.entry.domain.AdminAuditLog;
import com.shine902.entry.repository.AdminAuditLogRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 限流防伪造回归测试：客户端伪造 X-Forwarded-For 不能绕过按 IP 限流，也不能污染审计日志中的 IP。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RateLimitSpoofingTest {

    private static final int LOGIN_LIMIT_PER_MINUTE = 20;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AdminAuditLogRepository auditLogs;

    @Test
    void spoofedForwardedForCannotBypassLoginRateLimit() throws Exception {
        String remote = "10.8.0.1";
        String username = "spoof-" + System.nanoTime();

        for (int i = 1; i <= LOGIN_LIMIT_PER_MINUTE; i++) {
            assertThat(login(remote, "203.0.113." + i, username)).isEqualTo(401);
        }
        assertThat(login(remote, "203.0.113.250", username))
                .as("每次换伪造 IP 也必须被限流")
                .isEqualTo(429);

        List<AdminAuditLog> logs = auditLogs.findAll().stream()
                .filter(log -> username.equals(log.getAdminUsername()))
                .toList();
        assertThat(logs).hasSize(LOGIN_LIMIT_PER_MINUTE);
        assertThat(logs).allSatisfy(log -> assertThat(log.getIp()).isEqualTo(remote));
    }

    @Test
    void clientsBehindTrustedProxyAreLimitedSeparately() throws Exception {
        String proxy = "127.0.0.1";
        String username = "proxied-" + System.nanoTime();

        for (int i = 1; i <= LOGIN_LIMIT_PER_MINUTE; i++) {
            assertThat(login(proxy, "198.51.100.1", username)).isEqualTo(401);
        }
        assertThat(login(proxy, "198.51.100.1", username)).isEqualTo(429);
        assertThat(login(proxy, "198.51.100.2", username))
                .as("同一代理后的其他真实客户端不受影响")
                .isEqualTo(401);
    }

    private int login(String remoteAddr, String forwardedFor, String username) throws Exception {
        return mockMvc.perform(post("/api/admin/login")
                        .with(request -> {
                            request.setRemoteAddr(remoteAddr);
                            return request;
                        })
                        .header("X-Forwarded-For", forwardedFor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", "whatever"))))
                .andReturn().getResponse().getStatus();
    }
}
