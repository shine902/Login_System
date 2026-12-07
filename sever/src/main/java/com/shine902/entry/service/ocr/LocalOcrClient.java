package com.shine902.entry.service.ocr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shine902.entry.common.ApiException;
import com.shine902.entry.config.AppProperties;
import com.shine902.entry.dto.OcrResult;
import com.shine902.entry.support.IdCardValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Semaphore;

/**
 * 本地轻量 Python OCR Sidecar HTTP 客户端。
 *
 * <p>图片字节流仅在内存中组装为 multipart/form-data 发送，绝不写磁盘、绝不打印敏感明文；
 * 通过信号量限制最大并发推理数，避免突发识别请求耗尽本机 CPU/内存。</p>
 */
@Component
public class LocalOcrClient {

    private static final Logger log = LoggerFactory.getLogger(LocalOcrClient.class);

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final URI endpoint;
    private final Duration readTimeout;
    private final HttpClient httpClient;
    private final Semaphore concurrencyGate;

    public LocalOcrClient(AppProperties properties) {
        AppProperties.Local local = properties.getOcr().getLocal();
        String rawEndpoint = local.getEndpoint() == null ? "" : local.getEndpoint().trim();
        this.endpoint = rawEndpoint.isEmpty() ? null : URI.create(rawEndpoint);
        Duration connectTimeout = positiveOrDefault(local.getConnectTimeout(), Duration.ofSeconds(3));
        this.readTimeout = positiveOrDefault(local.getReadTimeout(), Duration.ofSeconds(10));
        int permits = Math.max(1, local.getMaxConcurrency());
        this.concurrencyGate = new Semaphore(permits);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .build();
    }

    public OcrResult recognize(byte[] imageBytes, String filename, String contentType) {
        if (endpoint == null) {
            throw ApiException.serviceUnavailable(50301, "身份证识别服务地址未配置，请手动填写身份信息");
        }
        if (!concurrencyGate.tryAcquire()) {
            throw ApiException.serviceUnavailable(50304, "当前识别人数较多，请稍后重试或手动填写");
        }
        try {
            return doRecognize(imageBytes, filename, contentType);
        } finally {
            concurrencyGate.release();
        }
    }

    private OcrResult doRecognize(byte[] imageBytes, String filename, String contentType) {
        String boundary = "----EntryOcrBoundary" + UUID.randomUUID().toString().replace("-", "");
        byte[] body = buildMultipartBody(boundary, imageBytes, safeFilename(filename), safeContentType(contentType));

        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header("Accept", "application/json")
                .timeout(readTimeout)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int status = response.statusCode();
            if (status >= 400 && status < 500) {
                String detail = extractDetail(response.body(), "上传的身份证照片无法识别，请重新拍摄");
                throw ApiException.badRequest(40006, detail);
            }
            if (status < 200 || status >= 300) {
                log.warn("本地 OCR Sidecar 返回异常状态码：{}", status);
                throw ApiException.serviceUnavailable(50303, "身份证识别服务暂时不可用，请手动填写");
            }

            JsonNode root = objectMapper.readTree(response.body());
            String name = sanitizeName(root.path("name").asText(""));
            String normalizedId = IdCardValidator.normalize(root.path("idCardNo").asText(""));
            String idCardNo = IdCardValidator.isValid(normalizedId) ? normalizedId : "";

            if (name.isEmpty() && idCardNo.isEmpty()) {
                throw ApiException.badRequest(40006, "未识别到身份证信息，请重新拍摄或手动填写");
            }
            return new OcrResult(name, idCardNo);
        } catch (ApiException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw ApiException.serviceUnavailable(50303, "身份证识别被中断，请手动填写");
        } catch (Exception ex) {
            log.warn("调用本地 OCR Sidecar 失败：{}", ex.getMessage());
            throw ApiException.serviceUnavailable(50303, "身份证识别服务暂时不可用，请手动填写");
        }
    }

    private String extractDetail(String body, String fallback) {
        if (body == null || body.isBlank()) {
            return fallback;
        }
        try {
            JsonNode node = objectMapper.readTree(body);
            String detail = node.path("detail").asText("");
            if (!detail.isBlank()) {
                return detail;
            }
            String message = node.path("message").asText("");
            if (!message.isBlank()) {
                return message;
            }
        } catch (Exception ignored) {
            // 非 JSON 错误体直接走默认中文提示
        }
        return fallback;
    }

    private static byte[] buildMultipartBody(String boundary, byte[] fileBytes,
                                             String filename, String contentType) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream(fileBytes.length + 256);
            String header = "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n"
                    + "Content-Type: " + contentType + "\r\n\r\n";
            out.write(header.getBytes(StandardCharsets.UTF_8));
            out.write(fileBytes);
            out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
            return out.toByteArray();
        } catch (IOException ex) {
            throw ApiException.internal("构造识别请求失败");
        }
    }

    private static String safeFilename(String filename) {
        if (filename == null || filename.isBlank()) {
            return "id-card.jpg";
        }
        String cleaned = filename.replaceAll("[^A-Za-z0-9._-]", "");
        return cleaned.isEmpty() ? "id-card.jpg" : cleaned;
    }

    private static String safeContentType(String contentType) {
        if (contentType == null || !contentType.toLowerCase().startsWith("image/")) {
            return "application/octet-stream";
        }
        return contentType.replaceAll("[\\r\\n]", "");
    }

    private static String sanitizeName(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        return trimmed.length() > 30 ? trimmed.substring(0, 30) : trimmed;
    }

    private static Duration positiveOrDefault(Duration value, Duration fallback) {
        return value != null && !value.isZero() && !value.isNegative() ? value : fallback;
    }
}
