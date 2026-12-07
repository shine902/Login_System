package com.shine902.entry.service;

import com.shine902.entry.common.ApiException;
import com.shine902.entry.domain.EntryReason;
import com.shine902.entry.dto.PublicReasonView;
import com.shine902.entry.dto.ReasonRequest;
import com.shine902.entry.dto.ReasonView;
import com.shine902.entry.repository.EntryReasonRepository;
import com.shine902.entry.security.AdminContext;
import com.shine902.entry.support.Times;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class ReasonService {

    private final EntryReasonRepository reasons;
    private final AuditService auditService;

    public ReasonService(EntryReasonRepository reasons, AuditService auditService) {
        this.reasons = reasons;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<ReasonView> listAll() {
        return reasons.findAllByOrderBySortOrderAscIdAsc().stream()
                .map(ReasonView::of)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<PublicReasonView> listEnabled() {
        return reasons.findByEnabledTrueOrderBySortOrderAscIdAsc().stream()
                .map(PublicReasonView::of)
                .toList();
    }

    @Transactional
    public ReasonView create(ReasonRequest request, String ip) {
        String name = normalizeName(request.name());
        if (reasons.existsByName(name)) {
            throw ApiException.conflict(40901, "该入场事由已存在");
        }

        LocalDateTime now = Times.now();
        String operator = AdminContext.current().username();

        EntryReason reason = new EntryReason();
        reason.setName(name);
        reason.setDescription(trimToNull(request.description()));
        reason.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());
        reason.setEnabled(request.enabled() == null || request.enabled());
        reason.setCreatedBy(operator);
        reason.setUpdatedBy(operator);
        reason.setCreatedAt(now);
        reason.setUpdatedAt(now);
        reasons.save(reason);

        auditService.record("REASON_CREATE", "ENTRY_REASON", String.valueOf(reason.getId()),
                "新增入场事由：" + name, ip);
        return ReasonView.of(reason);
    }

    @Transactional
    public ReasonView update(Long id, ReasonRequest request, String ip) {
        EntryReason reason = reasons.findById(id)
                .orElseThrow(() -> ApiException.notFound(40402, "入场事由不存在"));

        String name = normalizeName(request.name());
        if (reasons.existsByNameAndIdNot(name, id)) {
            throw ApiException.conflict(40901, "该入场事由已存在");
        }

        reason.setName(name);
        reason.setDescription(trimToNull(request.description()));
        if (request.sortOrder() != null) {
            reason.setSortOrder(request.sortOrder());
        }
        if (request.enabled() != null) {
            reason.setEnabled(request.enabled());
        }
        reason.setUpdatedBy(AdminContext.current().username());
        reason.setUpdatedAt(Times.now());
        reasons.save(reason);

        auditService.record("REASON_UPDATE", "ENTRY_REASON", String.valueOf(id),
                "修改入场事由：" + name, ip);
        return ReasonView.of(reason);
    }

    @Transactional
    public void disable(Long id, String ip) {
        EntryReason reason = reasons.findById(id)
                .orElseThrow(() -> ApiException.notFound(40402, "入场事由不存在"));
        reason.setEnabled(false);
        reason.setUpdatedBy(AdminContext.current().username());
        reason.setUpdatedAt(Times.now());
        reasons.save(reason);

        auditService.record("REASON_DISABLE", "ENTRY_REASON", String.valueOf(id),
                "停用入场事由：" + reason.getName(), ip);
    }

    private static String normalizeName(String value) {
        String name = value == null ? "" : value.trim();
        if (name.isEmpty()) {
            throw ApiException.badRequest(40001, "事由名称不能为空");
        }
        if (name.length() > 50) {
            throw ApiException.badRequest(40001, "事由名称不能超过 50 个字符");
        }
        return name;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
