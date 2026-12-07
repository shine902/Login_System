package com.shine902.entry.service;

import com.shine902.entry.common.ApiException;
import com.shine902.entry.domain.AdminAuditLog;
import com.shine902.entry.repository.AdminAuditLogRepository;
import com.shine902.entry.security.AdminContext;
import com.shine902.entry.security.AdminPrincipal;
import com.shine902.entry.support.Times;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
public class AuditService {

    private final AdminAuditLogRepository repository;

    public AuditService(AdminAuditLogRepository repository) {
        this.repository = repository;
    }

    public void record(String action, String targetType, String targetId, String detail, String ip) {
        AdminPrincipal principal = null;
        try {
            principal = AdminContext.current();
        } catch (ApiException ignored) {
            // 公开接口或登录失败时没有登录上下文
        }
        recordAs(principal == null ? null : principal.id(),
                principal == null ? null : principal.username(),
                action, targetType, targetId, detail, ip);
    }

    public void recordAs(Long adminId, String adminUsername, String action, String targetType,
                         String targetId, String detail, String ip) {
        AdminAuditLog log = new AdminAuditLog();
        log.setAdminId(adminId);
        log.setAdminUsername(adminUsername);
        log.setAction(action);
        log.setTargetType(targetType);
        log.setTargetId(targetId);
        log.setDetail(detail == null ? null : detail.substring(0, Math.min(detail.length(), 500)));
        log.setIp(ip);
        log.setCreatedAt(Times.now());
        repository.save(log);
    }
}
