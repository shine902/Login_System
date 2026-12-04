package com.shine902.entry.service;

import com.shine902.entry.common.ApiException;
import com.shine902.entry.config.AppProperties;
import com.shine902.entry.dto.OcrResult;
import com.shine902.entry.service.ocr.TencentOcrClient;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Locale;

@Service
public class OcrService {

    private static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;

    private final AppProperties properties;
    private final TencentOcrClient tencentOcrClient;

    public OcrService(AppProperties properties, TencentOcrClient tencentOcrClient) {
        this.properties = properties;
        this.tencentOcrClient = tencentOcrClient;
    }

    public OcrResult recognize(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest(40001, "请上传身份证照片");
        }
        String contentType = file.getContentType();
        if (contentType == null || !contentType.toLowerCase(Locale.ROOT).startsWith("image/")) {
            throw ApiException.badRequest(40001, "仅支持 JPG、PNG 等图片格式");
        }
        if (file.getSize() > MAX_IMAGE_BYTES) {
            throw ApiException.badRequest(40001, "图片大小不能超过 10MB");
        }

        String provider = properties.getOcr().getProvider() == null
                ? "none"
                : properties.getOcr().getProvider().trim().toLowerCase(Locale.ROOT);

        try {
            byte[] bytes = file.getBytes();
            return switch (provider) {
                case "mock" -> new OcrResult(properties.getOcr().getMockName(),
                        properties.getOcr().getMockIdCardNo());
                case "tencent" -> tencentOcrClient.recognize(bytes);
                default -> throw ApiException.serviceUnavailable(50301,
                        "身份证识别服务未配置，请手动填写身份信息");
            };
        } catch (IOException ex) {
            throw ApiException.internal("读取上传图片失败");
        }
    }
}
