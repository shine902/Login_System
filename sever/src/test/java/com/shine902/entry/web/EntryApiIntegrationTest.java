package com.shine902.entry.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

        String createdEntry = mockMvc.perform(post("/api/entries")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.entryId").value(org.hamcrest.Matchers.startsWith("E20261204")))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String entryId = objectMapper.readTree(createdEntry).path("data").path("entryId").asText();

        mockMvc.perform(get("/api/admin/entries")
                        .header("Authorization", "Bearer " + token)
                        .param("search", "集成测试用户"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].name").value("集成测试用户"))
                .andExpect(jsonPath("$.data.items[0].idCardNo").value(VALID_ID_CARD))
                .andExpect(jsonPath("$.data.items[0].reasonName").value(reasonName))
                .andExpect(jsonPath("$.data.summary.total").isNumber());

        mockMvc.perform(get("/api/admin/entries")
                        .header("Authorization", "Bearer " + token)
                        .param("search", VALID_ID_CARD))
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
}