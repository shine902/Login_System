package com.shine902.entry.service;

import com.shine902.entry.common.ApiException;
import com.shine902.entry.config.AppProperties;
import com.shine902.entry.dto.OcrResult;
import com.shine902.entry.service.ocr.LocalOcrClient;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Locale;

@Service
public class OcrService {

    private static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;

    private final AppProperties properties;
    private final LocalOcrClient localOcrClient;

    public OcrService(AppProperties properties, LocalOcrClient localOcrClient) {
        this.properties = properties;
        this.localOcrClient = localOcrClient;
    }

    public OcrResult recognize(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest(40001, "请上传身份证照片");
        }
        if (file.getSize() > MAX_IMAGE_BYTES) {
            throw ApiException.badRequest(40001, "图片大小不能超过 10MB");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw ApiException.internal("读取上传图片失败");
        }

        String contentType = file.getContentType();
        // 兼容小程序 wx.uploadFile 可能传 application/octet-stream 的情况，结合魔数校验真实图片头
        if (!isImageHeader(bytes) && (contentType == null || !contentType.toLowerCase(Locale.ROOT).startsWith("image/"))) {
            throw ApiException.badRequest(40001, "仅支持 JPG、PNG、WebP 等图片格式");
        }

        String provider = properties.getOcr().getProvider() == null
                ? "none"
                : properties.getOcr().getProvider().trim().toLowerCase(Locale.ROOT);

        return switch (provider) {
            case "mock" -> new OcrResult(properties.getOcr().getMockName(),
                    properties.getOcr().getMockIdCardNo());
            case "local" -> localOcrClient.recognize(bytes, file.getOriginalFilename(), contentType);
            default -> throw ApiException.serviceUnavailable(50301,
                    "身份证识别服务未配置，请手动填写身份信息");
        };
    }

    static boolean isImageHeader(byte[] data) {
        if (data == null || data.length < 4) {
            return false;
        }
        // JPEG: FF D8 FF
        if ((data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8 && (data[2] & 0xFF) == 0xFF) {
            return true;
        }
        // PNG: 89 50 4E 47
        if ((data[0] & 0xFF) == 0x89 && data[1] == 'P' && data[2] == 'N' && data[3] == 'G') {
            return true;
        }
        // BMP: 42 4D
        if (data[0] == 'B' && data[1] == 'M') {
            return true;
        }
        // GIF: GIF8
        if (data[0] == 'G' && data[1] == 'I' && data[2] == 'F' && data[3] == '8') {
            return true;
        }
        // WebP: RIFF....WEBP
        return data.length >= 12
                && data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
                && data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P';
    }
}
