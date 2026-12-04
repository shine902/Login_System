package com.shine902.entry.web;

import com.shine902.entry.common.ApiResponse;
import com.shine902.entry.common.RateLimiter;
import com.shine902.entry.dto.OcrResult;
import com.shine902.entry.service.OcrService;
import com.shine902.entry.support.RequestUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;

@RestController
public class OcrController {

    private final OcrService ocrService;
    private final RateLimiter rateLimiter;

    public OcrController(OcrService ocrService, RateLimiter rateLimiter) {
        this.ocrService = ocrService;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping(path = "/api/ocr/id-card", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<OcrResult> recognize(@RequestPart("file") MultipartFile file,
                                            @RequestParam(value = "source", required = false) String source,
                                            HttpServletRequest request) {
        rateLimiter.check("ocr:" + RequestUtils.clientIp(request), 20, Duration.ofMinutes(1),
                "识别请求过于频繁，请稍后再试");
        return ApiResponse.ok("识别成功", ocrService.recognize(file));
    }
}
