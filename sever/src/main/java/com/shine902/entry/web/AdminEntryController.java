package com.shine902.entry.web;

import com.shine902.entry.common.ApiResponse;
import com.shine902.entry.dto.EntryIdCardView;
import com.shine902.entry.dto.EntryPageView;
import com.shine902.entry.service.EntryService;
import com.shine902.entry.support.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/admin/entries")
public class AdminEntryController {

    private final EntryService entryService;
    private final ClientIpResolver clientIpResolver;

    public AdminEntryController(EntryService entryService, ClientIpResolver clientIpResolver) {
        this.entryService = entryService;
        this.clientIpResolver = clientIpResolver;
    }

    @GetMapping
    public ApiResponse<EntryPageView> list(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String dateFrom,
            @RequestParam(required = false) String dateTo) {
        return ApiResponse.ok("查询成功",
                entryService.query(page, pageSize, search, dateFrom, dateTo));
    }

    @GetMapping("/export")
    public ApiResponse<EntryPageView> export(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String dateFrom,
            @RequestParam(required = false) String dateTo,
            HttpServletRequest request) {
        return ApiResponse.ok("导出成功",
                entryService.exportBatch(page, pageSize, search, dateFrom, dateTo, clientIpResolver.resolve(request)));
    }

    @GetMapping("/{entryId}/id-card")
    public ApiResponse<EntryIdCardView> revealIdCard(@PathVariable String entryId,
                                                     HttpServletRequest request) {
        return ApiResponse.ok("查询成功",
                entryService.revealIdCard(entryId, clientIpResolver.resolve(request)));
    }

    @DeleteMapping("/{entryId}")
    public ApiResponse<Map<String, String>> delete(@PathVariable String entryId,
                                                   HttpServletRequest request) {
        entryService.delete(entryId, clientIpResolver.resolve(request));
        return ApiResponse.ok("删除成功", Map.of("entryId", entryId));
    }
}
