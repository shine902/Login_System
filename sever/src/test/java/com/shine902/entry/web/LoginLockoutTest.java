package com.shine902.entry.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shine902.entry.domain.AdminAuditLog;
import com.shine902.entry.domain.AdminUser;
import com.shine902.entry.repository.AdminAuditLogRepository;
import com.shine902.entry.repository.AdminUserRepository;
import com.shine902.entry.security.PasswordHasher;
import com.shine902.entry.support.Times;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 登录失败锁定与失败审计回归测试：
 * 失败计数、锁定时间与 LOGIN_FAILED 审计日志必须在抛出 401 后仍然持久化，不能随事务回滚。
 *
 * <p>每个用例使用独立账号与独立来源 IP，避免影响共享上下文中的 admin 账号和登录限流桶。</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class LoginLockoutTest {

    private static final String CORRECT_PASSWORD = "correct-password";
    private static final String WRONG_PASSWORD = "wrong-password";
    private static final int MAX_FAILED_ATTEMPTS = 5;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AdminUserRepository adminUsers;

    @Autowired
    private AdminAuditLogRepository auditLogs;

    @Autowired
    private PasswordHasher passwordHasher;

    @Test
    void failedAttemptsArePersistedAndAccountGetsLocked() throws Exception {
        String username = createAdmin("lockout");
        String ip = "10.9.0.1";

        for (int i = 1; i < MAX_FAILED_ATTEMPTS; i++) {
            JsonNode body = login(username, WRONG_PASSWORD, ip, 401);
            assertThat(body.path("message").asText()).isEqualTo("账号或密码错误");
            assertThat(reload(username).getFailedAttempts())
                    .as("第 %d 次失败后计数应已落库", i)
                    .isEqualTo(i);
        }

        JsonNode lockedBody = login(username, WRONG_PASSWORD, ip, 401);
        assertThat(lockedBody.path("message").asText()).contains("锁定");

        AdminUser locked = reload(username);
        assertThat(locked.getLockedUntil()).isNotNull();
        assertThat(locked.getLockedUntil()).isAfter(Times.now());
        assertThat(locked.getFailedAttempts()).isZero();

        // 锁定期间即使密码正确也必须拒绝
        JsonNode rejected = login(username, CORRECT_PASSWORD, ip, 401);
        assertThat(rejected.path("message").asText()).isEqualTo("账号已锁定，请稍后再试");

        List<AdminAuditLog> failures = auditFor(username, "LOGIN_FAILED");
        assertThat(failures).hasSize(MAX_FAILED_ATTEMPTS);
        assertThat(failures).allSatisfy(log -> assertThat(log.getIp()).isEqualTo(ip));
    }

    @Test
    void lockedAccountCanLoginAfterLockExpires() throws Exception {
        String username = createAdmin("expired-lock");
        String ip = "10.9.0.2";

        AdminUser admin = reload(username);
        admin.setLockedUntil(Times.now().minusMinutes(1));
        admin.setFailedAttempts(3);
        adminUsers.save(admin);

        JsonNode body = login(username, CORRECT_PASSWORD, ip, 200);
        assertThat(body.path("data").path("token").asText()).isNotBlank();

        AdminUser after = reload(username);
        assertThat(after.getFailedAttempts()).isZero();
        assertThat(after.getLockedUntil()).isNull();
        assertThat(after.getLastLoginAt()).isNotNull();
        assertThat(auditFor(username, "LOGIN_SUCCESS")).hasSize(1);
    }

    @Test
    void successfulLoginResetsFailedAttempts() throws Exception {
        String username = createAdmin("reset");
        String ip = "10.9.0.3";

        login(username, WRONG_PASSWORD, ip, 401);
        login(username, WRONG_PASSWORD, ip, 401);
        assertThat(reload(username).getFailedAttempts()).isEqualTo(2);

        login(username, CORRECT_PASSWORD, ip, 200);
        assertThat(reload(username).getFailedAttempts()).isZero();
    }

    @Test
    void unknownUsernameFailureIsAudited() throws Exception {
        String username = "ghost-" + System.nanoTime();
        String ip = "10.9.0.4";

        JsonNode body = login(username, WRONG_PASSWORD, ip, 401);
        assertThat(body.path("message").asText()).isEqualTo("账号或密码错误");

        List<AdminAuditLog> failures = auditFor(username, "LOGIN_FAILED");
        assertThat(failures).hasSize(1);
        assertThat(failures.get(0).getAdminId()).isNull();
        assertThat(failures.get(0).getDetail()).isEqualTo("账号不存在");
        assertThat(failures.get(0).getIp()).isEqualTo(ip);
    }

    @Test
    void concurrentFailuresStillLockAccount() throws Exception {
        String username = createAdmin("concurrent");
        int attempts = 8;

        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        for (int i = 0; i < attempts; i++) {
            String ip = "10.9.1." + (i + 1);
            futures.add(pool.submit(() -> {
                start.await();
                return mockMvc.perform(post("/api/admin/login")
                                .with(request -> {
                                    request.setRemoteAddr(ip);
                                    return request;
                                })
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of(
                                        "username", username,
                                        "password", WRONG_PASSWORD))))
                        .andReturn().getResponse().getStatus();
            }));
        }
        start.countDown();
        for (Future<Integer> future : futures) {
            assertThat(future.get(30, TimeUnit.SECONDS)).isEqualTo(401);
        }
        pool.shutdown();

        AdminUser locked = reload(username);
        assertThat(locked.getLockedUntil())
                .as("并发失败不应丢失计数而绕过锁定")
                .isNotNull()
                .isAfter(Times.now());
        // 行锁保证串行：恰好 5 次密码校验失败被记录，其余请求在锁定检查处被拒绝
        assertThat(auditFor(username, "LOGIN_FAILED")).hasSize(MAX_FAILED_ATTEMPTS);
    }

    private String createAdmin(String prefix) {
        String username = prefix + "-" + System.nanoTime();
        LocalDateTime now = Times.now();
        AdminUser admin = new AdminUser();
        admin.setUsername(username);
        admin.setPasswordHash(passwordHasher.hash(CORRECT_PASSWORD));
        admin.setDisplayName("锁定测试");
        admin.setStatus("ACTIVE");
        admin.setCreatedAt(now);
        admin.setUpdatedAt(now);
        adminUsers.save(admin);
        return username;
    }

    private AdminUser reload(String username) {
        return adminUsers.findByUsername(username).orElseThrow();
    }

    private List<AdminAuditLog> auditFor(String username, String action) {
        return auditLogs.findAll().stream()
                .filter(log -> username.equals(log.getAdminUsername()))
                .filter(log -> action.equals(log.getAction()))
                .toList();
    }

    private JsonNode login(String username, String password, String ip, int expectedStatus) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/admin/login")
                        .with(request -> {
                            request.setRemoteAddr(ip);
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", password))))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(expectedStatus);
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
