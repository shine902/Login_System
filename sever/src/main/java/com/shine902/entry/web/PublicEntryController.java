package com.shine902.entry.web;

import com.shine902.entry.common.ApiException;
import com.shine902.entry.common.ApiResponse;
import com.shine902.entry.common.RateLimiter;
import com.shine902.entry.dto.EntryCreateRequest;
import com.shine902.entry.dto.EntryCreateResponse;
import com.shine902.entry.dto.PublicReasonView;
import com.shine902.entry.service.EntryService;
import com.shine902.entry.service.ReasonService;
import com.shine902.entry.support.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.List;

@RestController
public class PublicEntryController {

    private final EntryService entryService;
    private final ReasonService reasonService;
    private final RateLimiter rateLimiter;
    private final ClientIpResolver clientIpResolver;

    public PublicEntryController(EntryService entryService, ReasonService reasonService,
                                 RateLimiter rateLimiter, ClientIpResolver clientIpResolver) {
        this.entryService = entryService;
        this.reasonService = reasonService;
        this.rateLimiter = rateLimiter;
        this.clientIpResolver = clientIpResolver;
    }

    @PostMapping("/api/entries")
    public ApiResponse<EntryCreateResponse> create(@Valid @RequestBody EntryCreateRequest request,
                                                   HttpServletRequest httpRequest) {
        rateLimiter.check("entry:" + clientIpResolver.resolve(httpRequest), 30, Duration.ofMinutes(1),
                "提交过于频繁，请稍后再试");
        return ApiResponse.ok("登记成功", entryService.create(request));
    }

    @GetMapping({"/api/entry-reasons", "/api/public/entry-reasons"})
    public ApiResponse<List<PublicReasonView>> reasons() {
        return ApiResponse.ok("查询成功", reasonService.listEnabled());
    }
}
