package com.shine902.entry.web;

import com.shine902.entry.common.ApiResponse;
import com.shine902.entry.support.Times;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 服务首页与健康检查：浏览器直接打开 8080 时给出可读的服务信息，而不是空白页或 404。
 */
@RestController
public class HealthController {

    private final JdbcTemplate jdbcTemplate;

    public HealthController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/")
    public ApiResponse<Map<String, Object>> index() {
        Map<String, Object> endpoints = new LinkedHashMap<>();
        endpoints.put("登录", "POST /api/admin/login");
        endpoints.put("入场记录", "GET /api/admin/entries");
        endpoints.put("入场事由（管理）", "GET /api/admin/reasons");
        endpoints.put("入场事由（小程序）", "GET /api/entry-reasons");
        endpoints.put("提交登记", "POST /api/entries");
        endpoints.put("身份证识别", "POST /api/ocr/id-card");
        endpoints.put("健康检查", "GET /api/health");

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("service", "entry-server");
        data.put("description", "入场登记系统后端 API（管理后台请访问 http://127.0.0.1:4173）");
        data.put("status", "UP");
        data.put("time", Times.format(LocalDateTime.now(Times.ZONE)));
        data.put("endpoints", endpoints);
        return ApiResponse.ok(data);
    }

    @GetMapping("/api/health")
    public ResponseEntity<ApiResponse<Map<String, Object>>> health() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("service", "entry-server");
        data.put("time", Times.format(LocalDateTime.now(Times.ZONE)));
        try {
            jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            data.put("database", "UP");
            data.put("status", "UP");
            return ResponseEntity.ok(ApiResponse.ok(data));
        } catch (RuntimeException ex) {
            data.put("database", "DOWN");
            data.put("status", "DOWN");
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new ApiResponse<>(50300, "数据库连接不可用", data));
        }
    }
}
