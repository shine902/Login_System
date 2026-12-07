package com.shine902.entry.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shine902.entry.config.AppProperties;
import com.shine902.entry.domain.AdminAuditLog;
import com.shine902.entry.repository.AdminAuditLogRepository;
import com.shine902.entry.support.IdCardValidator;
import com.shine902.entry.support.Times;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EntryApiIntegrationTest {

    private static final String VALID_ID_CARD = "11010519491231002X";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AdminAuditLogRepository auditLogs;

    @Autowired
    private AppProperties appProperties;

    @Test
    void loginReturnsToken() throws Exception {
        mockMvc.perform(post("/api/admin/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"test-password\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andExpect(jsonPath("$.data.admin.username").value("admin"));
    }

    @Test
    void rejectsWrongPassword() throws Exception {
        mockMvc.perform(post("/api/admin/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
    }

    @Test
    void rejectsAdminApiWithoutToken() throws Exception {
        mockMvc.perform(get("/api/admin/entries"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
    }

    @Test
    void rejectsInvalidIdCard() throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", "测试用户");
        payload.put("idCardNo", "110105194912310021");

        mockMvc.perform(post("/api/entries")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40003));
    }

    @Test
    void rejectsEntryWithoutReason() throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", "无事由用户");
        payload.put("idCardNo", VALID_ID_CARD);
        payload.put("entryTime", "2026-12-04 09:30:00");

        mockMvc.perform(post("/api/entries")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40004));
    }

    @Test
    void ocrReturnsMockResult() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "id-card.png", "image/png",
                new byte[]{(byte) 0x89, 'P', 'N', 'G'});

        mockMvc.perform(multipart("/api/ocr/id-card").file(file).param("source", "wechat-mini-program"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("张三"))
                .andExpect(jsonPath("$.data.idCardNo").value(VALID_ID_CARD));
    }

    @Test
    void adminCanManageReasonsAndEntries() throws Exception {
        String token = login();
        String reasonName = "单元测试事由-" + System.nanoTime();

        String created = mockMvc.perform(post("/api/admin/reasons")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", reasonName,
                                "description", "集成测试创建",
                                "sortOrder", 99))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value(reasonName))
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        long reasonId = objectMapper.readTree(created).path("data").path("id").asLong();

        mockMvc.perform(get("/api/entry-reasons"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.name == '" + reasonName + "')]").exists());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", "集成测试用户");
        payload.put("idCardNo", VALID_ID_CARD);
        payload.put("entryTime", "2026-12-04 09:30:00");
        payload.put("source", "wechat-mini-program");
        payload.put("reasonId", reasonId);

        String expectedPrefix = "E" + Times.DAY_KEY.format(Times.now());
        String createdEntry = mockMvc.perform(post("/api/entries")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.entryId").value(org.hamcrest.Matchers.startsWith(expectedPrefix)))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String entryId = objectMapper.readTree(createdEntry).path("data").path("entryId").asText();

        mockMvc.perform(get("/api/admin/entries")
                        .header("Authorization", "Bearer " + token)
                        .param("search", "集成测试用户"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].name").value("集成测试用户"))
                .andExpect(jsonPath("$.data.items[0].idCardNo").value(IdCardValidator.mask(VALID_ID_CARD)))
                .andExpect(jsonPath("$.data.items[0].reasonName").value(reasonName))
                .andExpect(jsonPath("$.data.summary.total").isNumber());

        // 按需查看单条明文并写审计日志（日志不含完整明文）
        mockMvc.perform(get("/api/admin/entries/" + entryId + "/id-card")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.entryId").value(entryId))
                .andExpect(jsonPath("$.data.idCardNo").value(VALID_ID_CARD));

        assertThat(auditLogs.findAll()).anySatisfy(log -> {
            assertThat(log.getAction()).isEqualTo("ENTRY_VIEW_ID_CARD");
            assertThat(log.getTargetId()).isEqualTo(entryId);
            assertThat(log.getDetail()).doesNotContain(VALID_ID_CARD);
        });

        // 专用导出接口返回完整明文并写导出审计日志（搜索条件中的完整身份证号亦脱敏）
        mockMvc.perform(get("/api/admin/entries/export")
                        .header("Authorization", "Bearer " + token)
                        .param("search", VALID_ID_CARD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].idCardNo").value(VALID_ID_CARD));

        assertThat(auditLogs.findAll()).anySatisfy(log -> {
            assertThat(log.getAction()).isEqualTo("ENTRY_EXPORT");
            assertThat(log.getDetail()).contains(IdCardValidator.mask(VALID_ID_CARD));
            assertThat(log.getDetail()).doesNotContain(VALID_ID_CARD);
        });

        mockMvc.perform(get("/api/admin/entries")
                        .header("Authorization", "Bearer " + token)
                        .param("search", VALID_ID_CARD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        // 末位为 X 的尾号搜索（含小写 x）也应命中
        mockMvc.perform(get("/api/admin/entries")
                        .header("Authorization", "Bearer " + token)
                        .param("search", "002x"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mockMvc.perform(delete("/api/admin/entries/" + entryId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.entryId").value(entryId));

        mockMvc.perform(get("/api/admin/entries")
                        .header("Authorization", "Bearer " + token)
                        .param("search", "集成测试用户"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        mockMvc.perform(delete("/api/admin/entries/" + entryId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());

        // 已删除记录不允许再查看明文
        mockMvc.perform(get("/api/admin/entries/" + entryId + "/id-card")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
    }

    @Test
    void enforcesPageSizeAndMaxExportRowsLimits() throws Exception {
        String token = login();

        // 列表分页上限收紧为 100
        mockMvc.perform(get("/api/admin/entries")
                        .header("Authorization", "Bearer " + token)
                        .param("pageSize", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        // 导出单批上限为 1000
        mockMvc.perform(get("/api/admin/entries/export")
                        .header("Authorization", "Bearer " + token)
                        .param("pageSize", "1001"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        String id1 = validIdCard("11010519920102101");
        String id2 = validIdCard("11010519920103101");
        String e1 = objectMapper.readTree(mockMvc.perform(post("/api/entries")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "导出限额甲", "idCardNo", id1, "reasonId", 1))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("entryId").asText();
        String e2 = objectMapper.readTree(mockMvc.perform(post("/api/entries")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "导出限额乙", "idCardNo", id2, "reasonId", 1))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("entryId").asText();

        long originalMax = appProperties.getEntry().getMaxExportRows();
        try {
            appProperties.getEntry().setMaxExportRows(1);
            mockMvc.perform(get("/api/admin/entries/export")
                            .header("Authorization", "Bearer " + token)
                            .param("search", "导出限额"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40007));

            // 放宽回正常上限后分页导出（每页 1 条分两批）可完整拉齐
            appProperties.getEntry().setMaxExportRows(originalMax);
            mockMvc.perform(get("/api/admin/entries/export")
                            .header("Authorization", "Bearer " + token)
                            .param("search", "导出限额")
                            .param("page", "1")
                            .param("pageSize", "1"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(2))
                    .andExpect(jsonPath("$.data.items.length()").value(1));
            mockMvc.perform(get("/api/admin/entries/export")
                            .header("Authorization", "Bearer " + token)
                            .param("search", "导出限额")
                            .param("page", "2")
                            .param("pageSize", "1"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(2))
                    .andExpect(jsonPath("$.data.items.length()").value(1));
        } finally {
            appProperties.getEntry().setMaxExportRows(originalMax);
            mockMvc.perform(delete("/api/admin/entries/" + e1).header("Authorization", "Bearer " + token));
            mockMvc.perform(delete("/api/admin/entries/" + e2).header("Authorization", "Bearer " + token));
        }
    }

    @Test
    void rejectsReasonNameOnlyWithoutReasonId() throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", "绕过事由用户");
        payload.put("idCardNo", validIdCard("11010519900202101"));
        payload.put("reasonName", "客户端自造事由");

        mockMvc.perform(post("/api/entries")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40004));
    }

    @Test
    void rejectsDisabledReason() throws Exception {
        String token = login();
        String reasonName = "已停用事由-" + System.nanoTime();
        String created = mockMvc.perform(post("/api/admin/reasons")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", reasonName))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        long reasonId = objectMapper.readTree(created).path("data").path("id").asLong();

        mockMvc.perform(delete("/api/admin/reasons/" + reasonId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", "停用事由用户");
        payload.put("idCardNo", validIdCard("11010519900203101"));
        payload.put("reasonId", reasonId);

        mockMvc.perform(post("/api/entries")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40004));
    }

    @Test
    void ignoresClientForgedEntryTimeReasonNameAndSource() throws Exception {
        String token = login();
        String uniqueName = "防伪造用户" + (System.nanoTime() % 100000);
        String idCard = validIdCard("11010519900304101");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", "  " + uniqueName + "\r\n");
        payload.put("idCardNo", idCard);
        payload.put("reasonId", 1);
        payload.put("reasonName", "客户端伪造事由");
        payload.put("entryTime", "2099-01-01 00:00:00");
        payload.put("entryTimestamp", 4070908800000L);
        payload.put("source", "evil-script-source");

        String todayPrefix = "E" + Times.DAY_KEY.format(Times.now());
        String created = mockMvc.perform(post("/api/entries")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.entryId").value(org.hamcrest.Matchers.startsWith(todayPrefix)))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String entryId = objectMapper.readTree(created).path("data").path("entryId").asText();

        mockMvc.perform(get("/api/admin/entries")
                        .header("Authorization", "Bearer " + token)
                        .param("search", uniqueName))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].name").value(uniqueName))
                .andExpect(jsonPath("$.data.items[0].reasonName").value("应急局考试"))
                .andExpect(jsonPath("$.data.items[0].source").value("wechat-mini-program"))
                .andExpect(jsonPath("$.data.items[0].entryTime").value(
                        org.hamcrest.Matchers.startsWith(Times.DATE_ONLY.format(Times.now()))));

        mockMvc.perform(delete("/api/admin/entries/" + entryId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void rejectsDuplicateSubmissionWithinWindowAndAllowsAfterSoftDelete() throws Exception {
        String token = login();
        String idCard = validIdCard("11010519900405101");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", "防重提交用户");
        payload.put("idCardNo", idCard);
        payload.put("reasonId", 1);

        String first = mockMvc.perform(post("/api/entries")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String entryId = objectMapper.readTree(first).path("data").path("entryId").asText();

        // 窗口期内同一身份证再次提交被 409 拦截
        mockMvc.perform(post("/api/entries")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40902));

        // 管理员软删除误填记录后，允许立即重新提交
        mockMvc.perform(delete("/api/admin/entries/" + entryId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/entries")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk());
    }

    @Test
    void searchesByIdCardSuffixIncludingXAndDoesNotFalseMatchMixedText() throws Exception {
        String token = login();
        // 构造一个末位为 X、另一个末位为数字的身份证用于隔离测试
        String xIdCard = "11010519491231002X";
        String numericIdCard = validIdCard("11010519910607123");
        String numericSuffix = numericIdCard.substring(14);

        String xCreated = mockMvc.perform(post("/api/entries")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "尾号字母用户",
                                "idCardNo", xIdCard,
                                "reasonId", 1))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String xEntryId = objectMapper.readTree(xCreated).path("data").path("entryId").asText();

        String numCreated = mockMvc.perform(post("/api/entries")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "尾号数字用户",
                                "idCardNo", numericIdCard,
                                "reasonId", 1))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String numEntryId = objectMapper.readTree(numCreated).path("data").path("entryId").asText();

        try {
            // 大写尾号 002X
            mockMvc.perform(get("/api/admin/entries")
                            .header("Authorization", "Bearer " + token)
                            .param("search", "002X"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(1))
                    .andExpect(jsonPath("$.data.items[0].name").value("尾号字母用户"));

            // 小写尾号带空格 " 002x "
            mockMvc.perform(get("/api/admin/entries")
                            .header("Authorization", "Bearer " + token)
                            .param("search", " 002x "))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(1))
                    .andExpect(jsonPath("$.data.items[0].name").value("尾号字母用户"));

            // 完整身份证号小写 x
            mockMvc.perform(get("/api/admin/entries")
                            .header("Authorization", "Bearer " + token)
                            .param("search", xIdCard.toLowerCase()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(1))
                    .andExpect(jsonPath("$.data.items[0].name").value("尾号字母用户"));

            // 纯数字尾号精确匹配
            mockMvc.perform(get("/api/admin/entries")
                            .header("Authorization", "Bearer " + token)
                            .param("search", numericSuffix))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(1))
                    .andExpect(jsonPath("$.data.items[0].name").value("尾号数字用户"));

            // 含中文的混合关键词（如 "不存在姓名002x"）不应误命中尾号 002X 的记录
            mockMvc.perform(get("/api/admin/entries")
                            .header("Authorization", "Bearer " + token)
                            .param("search", "不存在姓名002x"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(0));
        } finally {
            mockMvc.perform(delete("/api/admin/entries/" + xEntryId)
                    .header("Authorization", "Bearer " + token));
            mockMvc.perform(delete("/api/admin/entries/" + numEntryId)
                    .header("Authorization", "Bearer " + token));
        }
    }

    @Test
    void ocrAcceptsOctetStreamWithValidImageMagicBytes() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "photo.jpg", "application/octet-stream",
                new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0});

        mockMvc.perform(multipart("/api/ocr/id-card").file(file).param("source", "wechat-mini-program"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("张三"));
    }

    @Test
    void duplicateReasonNameIsRejected() throws Exception {
        String token = login();
        String name = "重复事由-" + System.nanoTime();
        String body = objectMapper.writeValueAsString(Map.of("name", name));

        mockMvc.perform(post("/api/admin/reasons")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/admin/reasons")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40901));
    }

    private String login() throws Exception {
        String body = mockMvc.perform(post("/api/admin/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"test-password\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode node = objectMapper.readTree(body);
        String token = node.path("data").path("token").asText();
        assertThat(token).isNotBlank();
        return token;
    }

    private static String validIdCard(String first17) {
        int[] weights = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
        char[] codes = {'1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'};
        int sum = 0;
        for (int i = 0; i < 17; i++) {
            sum += (first17.charAt(i) - '0') * weights[i];
        }
        return first17 + codes[sum % 11];
    }
}