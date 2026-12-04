package com.shine902.entry.service;

import com.shine902.entry.common.ApiException;
import com.shine902.entry.common.RateLimiter;
import com.shine902.entry.config.AppProperties;
import com.shine902.entry.domain.AdminUser;
import com.shine902.entry.dto.AdminInfo;
import com.shine902.entry.dto.LoginRequest;
import com.shine902.entry.dto.LoginResponse;
import com.shine902.entry.repository.AdminUserRepository;
import com.shine902.entry.security.PasswordHasher;
import com.shine902.entry.security.TokenService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;

@Service
public class AuthService {

    private final AdminUserRepository adminUsers;
    private final PasswordHasher passwordHasher;
    private final TokenService tokenService;
    private final AuditService auditService;
    private final RateLimiter rateLimiter;
    private final AppProperties properties;

    public AuthService(AdminUserRepository adminUsers,
                       PasswordHasher passwordHasher,
                       TokenService tokenService,
                       AuditService auditService,
                       RateLimiter rateLimiter,
                       AppProperties properties) {
        this.adminUsers = adminUsers;
        this.passwordHasher = passwordHasher;
        this.tokenService = tokenService;
        this.auditService = auditService;
        this.rateLimiter = rateLimiter;
        this.properties = properties;
    }

    @Transactional
    public LoginResponse login(LoginRequest request, String ip) {
        rateLimiter.check("login:" + ip, 20, Duration.ofMinutes(1), "登录尝试过于频繁，请稍后再试");

        LocalDateTime now = LocalDateTime.now();
        String username = request.username().trim();
        AdminUser admin = adminUsers.findByUsername(username).orElse(null);

        if (admin == null) {
            auditService.recordAs(null, username, "LOGIN_FAILED", "ADMIN", null, "账号不存在", ip);
            throw ApiException.unauthorized("账号或密码错误");
        }
        if (admin.isLocked(now)) {
            throw ApiException.unauthorized("账号已锁定，请稍后再试");
        }
        if (!admin.isActive()) {
            throw ApiException.forbidden("账号已停用，请联系系统管理员");
        }

        if (!passwordHasher.matches(request.password(), admin.getPasswordHash())) {
            int attempts = admin.getFailedAttempts() + 1;
            admin.setFailedAttempts(attempts);
            admin.setUpdatedAt(now);
            boolean locked = attempts >= properties.getAuth().getMaxFailedAttempts();
            if (locked) {
                admin.setLockedUntil(now.plus(properties.getAuth().getLockDuration()));
                admin.setFailedAttempts(0);
            }
            adminUsers.save(admin);
            auditService.recordAs(admin.getId(), admin.getUsername(), "LOGIN_FAILED", "ADMIN",
                    String.valueOf(admin.getId()), "密码错误，累计 " + attempts + " 次", ip);
            throw ApiException.unauthorized(locked
                    ? "密码错误次数过多，账号已临时锁定，请稍后再试"
                    : "账号或密码错误");
        }

        admin.setFailedAttempts(0);
        admin.setLockedUntil(null);
        admin.setLastLoginAt(now);
        admin.setUpdatedAt(now);
        adminUsers.save(admin);

        TokenService.IssuedToken issued = tokenService.issue(
                admin.getId(), admin.getUsername(), admin.getDisplayName());
        auditService.recordAs(admin.getId(), admin.getUsername(), "LOGIN_SUCCESS", "ADMIN",
                String.valueOf(admin.getId()), "登录成功", ip);

        return new LoginResponse(issued.token(), issued.expiresInSeconds(),
                new AdminInfo(admin.getUsername(), admin.getDisplayName()));
    }
}
