package com.shine902.entry.web;

import com.shine902.entry.common.ApiResponse;
import com.shine902.entry.dto.ReasonRequest;
import com.shine902.entry.dto.ReasonView;
import com.shine902.entry.service.ReasonService;
import com.shine902.entry.support.RequestUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin/reasons")
public class AdminReasonController {

    private final ReasonService reasonService;

    public AdminReasonController(ReasonService reasonService) {
        this.reasonService = reasonService;
    }

    @GetMapping
    public ApiResponse<List<ReasonView>> list() {
        return ApiResponse.ok("查询成功", reasonService.listAll());
    }

    @PostMapping
    public ApiResponse<ReasonView> create(@Valid @RequestBody ReasonRequest request,
                                          HttpServletRequest httpRequest) {
        return ApiResponse.ok("新增成功",
                reasonService.create(request, RequestUtils.clientIp(httpRequest)));
    }

    @PutMapping("/{id}")
    public ApiResponse<ReasonView> update(@PathVariable Long id,
                                          @Valid @RequestBody ReasonRequest request,
                                          HttpServletRequest httpRequest) {
        return ApiResponse.ok("保存成功",
                reasonService.update(id, request, RequestUtils.clientIp(httpRequest)));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> disable(@PathVariable Long id, HttpServletRequest request) {
        reasonService.disable(id, RequestUtils.clientIp(request));
        return ApiResponse.ok("已停用", null);
    }
}
