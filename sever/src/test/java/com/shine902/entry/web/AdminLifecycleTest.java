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

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 管理员密码修改、主动登出与停用后令牌即时失效集成测试。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminLifecycleTest {

    private static final String INITIAL_PASS = "InitPass123";
    private static final String NEW_PASS = "NewStrong456";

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
    void changePasswordInvalidatesOldTokenAndUpdatesCredentials() throws Exception {
        String username = createAdmin("chg");
        String oldToken = login(username, INITIAL_PASS, "10.11.0.1");

        // 校验旧密码错误、弱密码、与原密码相同均被拒绝
        mockMvc.perform(post("/api/admin/change-password")
                        .header("Authorization", "Bearer " + oldToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "currentPassword", "WrongPass1",
                                "newPassword", NEW_PASS))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40008));

        mockMvc.perform(post("/api/admin/change-password")
                        .header("Authorization", "Bearer " + oldToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "currentPassword", INITIAL_PASS,
                                "newPassword", "12345678"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mockMvc.perform(post("/api/admin/change-password")
                        .header("Authorization", "Bearer " + oldToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "currentPassword", INITIAL_PASS,
                                "newPassword", INITIAL_PASS))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        // 正常修改密码
        mockMvc.perform(post("/api/admin/change-password")
                        .header("Authorization", "Bearer " + oldToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "currentPassword", INITIAL_PASS,
                                "newPassword", NEW_PASS))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        // 旧 Token 立即失效
        mockMvc.perform(get("/api/admin/entries")
                        .header("Authorization", "Bearer " + oldToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));

        // 旧密码无法登录，新密码可以登录并正常访问管理端
        mockMvc.perform(post("/api/admin/login")
                        .with(req -> {
                            req.setRemoteAddr("10.11.0.2");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", INITIAL_PASS))))
                .andExpect(status().isUnauthorized());

        String newToken = login(username, NEW_PASS, "10.11.0.2");
        mockMvc.perform(get("/api/admin/entries")
                        .header("Authorization", "Bearer " + newToken))
                .andExpect(status().isOk());

        // 审计日志存在且不含任何密码明文
        List<AdminAuditLog> changeLogs = auditLogs.findAll().stream()
                .filter(log -> username.equals(log.getAdminUsername()))
                .filter(log -> "PASSWORD_CHANGE".equals(log.getAction()))
                .toList();
        assertThat(changeLogs).hasSize(1);
        assertThat(changeLogs.get(0).getDetail())
                .doesNotContain(INITIAL_PASS)
                .doesNotContain(NEW_PASS);
    }

    @Test
    void logoutImmediatelyRevokesTokenAndWritesAudit() throws Exception {
        String username = createAdmin("logout");
        String token = login(username, INITIAL_PASS, "10.11.0.3");

        mockMvc.perform(post("/api/admin/logout")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        // 退出后原 Token 立刻被拒绝
        mockMvc.perform(get("/api/admin/entries")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));

        assertThat(auditLogs.findAll()).anySatisfy(log -> {
            assertThat(log.getAdminUsername()).isEqualTo(username);
            assertThat(log.getAction()).isEqualTo("LOGOUT");
        });
    }

    @Test
    void disablingAdminImmediatelyRevokesActiveToken() throws Exception {
        String username = createAdmin("disable");
        String token = login(username, INITIAL_PASS, "10.11.0.4");

        // 停用账号前 Token 有效
        mockMvc.perform(get("/api/admin/entries")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        // 将账号置为 DISABLED 后，旧 Token 立即返回 403
        AdminUser admin = adminUsers.findByUsername(username).orElseThrow();
        admin.setStatus("DISABLED");
        adminUsers.save(admin);

        mockMvc.perform(get("/api/admin/entries")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
    }

    private String createAdmin(String prefix) {
        String username = prefix + "-" + System.nanoTime();
        LocalDateTime now = Times.now();
        AdminUser admin = new AdminUser();
        admin.setUsername(username);
        admin.setPasswordHash(passwordHasher.hash(INITIAL_PASS));
        admin.setDisplayName("生命周期测试");
        admin.setStatus("ACTIVE");
        admin.setCreatedAt(now);
        admin.setUpdatedAt(now);
        adminUsers.save(admin);
        return username;
    }

    private String login(String username, String password, String ip) throws Exception {
        String body = mockMvc.perform(post("/api/admin/login")
                        .with(req -> {
                            req.setRemoteAddr(ip);
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", password))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode node = objectMapper.readTree(body);
        String token = node.path("data").path("token").asText();
        assertThat(token).isNotBlank();
        return token;
    }
}
