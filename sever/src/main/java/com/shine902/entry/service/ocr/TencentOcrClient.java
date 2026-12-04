package com.shine902.entry.service.ocr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shine902.entry.common.ApiException;
import com.shine902.entry.config.AppProperties;
import com.shine902.entry.dto.OcrResult;
import com.shine902.entry.support.IdCardValidator;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;

/**
 * 腾讯云身份证 OCR（IDCardOCR）客户端，使用 TC3-HMAC-SHA256 签名。
 */
@Component
public class TencentOcrClient {

    private static final String SERVICE = "ocr";
    private static final String ACTION = "IDCardOCR";
    private static final String VERSION = "2018-11-19";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private final AppProperties properties;

    public TencentOcrClient(AppProperties properties) {
        this.properties = properties;
    }

    public OcrResult recognize(byte[] imageBytes) {
        AppProperties.Tencent tencent = properties.getOcr().getTencent();
        if (isBlank(tencent.getSecretId()) || isBlank(tencent.getSecretKey())) {
            throw ApiException.serviceUnavailable(50301, "身份证识别服务未配置，请手动填写身份信息");
        }

        String endpoint = tencent.getEndpoint();
        String timestamp = String.valueOf(System.currentTimeMillis() / 1000);
        String date = LocalDate.now(ZoneOffset.UTC).toString();
        String payload = "{\"ImageBase64\":\"" + Base64.getEncoder().encodeToString(imageBytes) + "\"}";

        String canonicalRequest = "POST\n/"
                + "\n"
                + "content-type:application/json; charset=utf-8\n"
                + "host:" + endpoint + "\n"
                + "\n"
                + "content-type;host\n"
                + sha256Hex(payload);
        String scope = date + "/" + SERVICE + "/tc3_request";
        String stringToSign = "TC3-HMAC-SHA256\n" + timestamp + "\n" + scope + "\n" + sha256Hex(canonicalRequest);

        byte[] secretDate = hmac(("TC3" + tencent.getSecretKey()).getBytes(StandardCharsets.UTF_8), date);
        byte[] secretService = hmac(secretDate, SERVICE);
        byte[] secretSigning = hmac(secretService, "tc3_request");
        String signature = HexFormat.of().formatHex(hmac(secretSigning, stringToSign));

        String authorization = "TC3-HMAC-SHA256 Credential=" + tencent.getSecretId() + "/" + scope
                + ", SignedHeaders=content-type;host, Signature=" + signature;

        HttpRequest request = HttpRequest.newBuilder(URI.create("https://" + endpoint))
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Host", endpoint)
                .header("X-TC-Action", ACTION)
                .header("X-TC-Version", VERSION)
                .header("X-TC-Timestamp", timestamp)
                .header("X-TC-Region", tencent.getRegion())
                .header("Authorization", authorization)
                .timeout(Duration.ofSeconds(10))
                .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode result = root.path("Response");
            if (result.has("Error")) {
                throw ApiException.serviceUnavailable(50302,
                        "身份证识别失败：" + result.path("Error").path("Message").asText("请稍后重试"));
            }
            String name = result.path("Name").asText("");
            String idCardNo = IdCardValidator.normalize(result.path("IdNum").asText(""));
            if (name.isBlank() || idCardNo.isBlank()) {
                throw ApiException.badRequest(40006, "未识别到身份证信息，请手动填写");
            }
            return new OcrResult(name.trim(), idCardNo);
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw ApiException.serviceUnavailable(50303, "身份证识别服务暂时不可用，请手动填写");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String sha256Hex(String content) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("签名计算失败", ex);
        }
    }

    private static byte[] hmac(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException("签名计算失败", ex);
        }
    }
}
