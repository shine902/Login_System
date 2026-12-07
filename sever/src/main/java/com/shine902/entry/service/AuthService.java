package com.shine902.entry.service;

import com.shine902.entry.common.ApiException;
import com.shine902.entry.common.RateLimiter;
import com.shine902.entry.config.AppProperties;
import com.shine902.entry.domain.AdminUser;
import com.shine902.entry.dto.AdminInfo;
import com.shine902.entry.dto.ChangePasswordRequest;
import com.shine902.entry.dto.LoginRequest;
import com.shine902.entry.dto.LoginResponse;
import com.shine902.entry.repository.AdminUserRepository;
import com.shine902.entry.security.AdminContext;
import com.shine902.entry.security.PasswordHasher;
import com.shine902.entry.security.TokenService;
import com.shine902.entry.support.Times;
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

    /**
     * 管理员登录。
     *
     * <p>登录失败时需要先持久化失败计数、锁定时间和 LOGIN_FAILED 审计日志，再抛出 401。
     * {@link ApiException} 是 RuntimeException，Spring 默认会回滚事务，导致上述写入全部丢失、
     * 锁定机制失效，因此这里显式声明 {@code noRollbackFor = ApiException.class}。
     * 其它非预期异常（数据库错误等）仍按默认规则回滚。</p>
     */
    @Transactional(noRollbackFor = ApiException.class)
    public LoginResponse login(LoginRequest request, String ip) {
        rateLimiter.check("login:" + ip, 20, Duration.ofMinutes(1), "登录尝试过于频繁，请稍后再试");

        LocalDateTime now = Times.now();
        String username = request.username().trim();
        AdminUser admin = adminUsers.findByUsernameForUpdate(username).orElse(null);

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

        // 先签发令牌：若签发失败（ApiException 不回滚），不会留下「已登录」的状态更新
        TokenService.IssuedToken issued = tokenService.issue(
                admin.getId(), admin.getUsername(), admin.getDisplayName(), admin.getTokenVersion());

        admin.setFailedAttempts(0);
        admin.setLockedUntil(null);
        admin.setLastLoginAt(now);
        admin.setUpdatedAt(now);
        adminUsers.save(admin);

        auditService.recordAs(admin.getId(), admin.getUsername(), "LOGIN_SUCCESS", "ADMIN",
                String.valueOf(admin.getId()), "登录成功", ip);

        return new LoginResponse(issued.token(), issued.expiresInSeconds(),
                new AdminInfo(admin.getUsername(), admin.getDisplayName()));
    }

    @Transactional(noRollbackFor = ApiException.class)
    public void changePassword(ChangePasswordRequest request, String ip) {
        String username = AdminContext.current().username();
        rateLimiter.check("change-password:" + username, 10, Duration.ofMinutes(1),
                "修改密码尝试过于频繁，请稍后再试");
        AdminUser admin = adminUsers.findByUsernameForUpdate(username)
                .orElseThrow(() -> ApiException.unauthorized("登录已失效，请重新登录"));

        if (!passwordHasher.matches(request.currentPassword(), admin.getPasswordHash())) {
            auditService.record("PASSWORD_CHANGE_FAILED", "ADMIN", String.valueOf(admin.getId()),
                    "修改密码失败：当前密码不正确", ip);
            throw ApiException.badRequest(40008, "当前密码不正确");
        }

        String newPassword = request.newPassword();
        validateNewPassword(newPassword, request.currentPassword());

        admin.setPasswordHash(passwordHasher.hash(newPassword));
        admin.bumpTokenVersion();
        admin.setUpdatedAt(Times.now());
        adminUsers.save(admin);

        auditService.record("PASSWORD_CHANGE", "ADMIN", String.valueOf(admin.getId()),
                "管理员主动修改登录密码", ip);
    }

    @Transactional
    public void logout(String ip) {
        String username = AdminContext.current().username();
        AdminUser admin = adminUsers.findByUsernameForUpdate(username)
                .orElseThrow(() -> ApiException.unauthorized("登录已失效，请重新登录"));

        admin.bumpTokenVersion();
        admin.setUpdatedAt(Times.now());
        adminUsers.save(admin);

        auditService.record("LOGOUT", "ADMIN", String.valueOf(admin.getId()), "退出登录", ip);
    }

    private static void validateNewPassword(String newPassword, String currentPassword) {
        if (newPassword == null || newPassword.length() < 8 || newPassword.length() > 72) {
            throw ApiException.badRequest(40001, "新密码长度需在 8-72 个字符之间");
        }
        if (newPassword.equals(currentPassword)) {
            throw ApiException.badRequest(40001, "新密码不能与当前密码相同");
        }
        boolean hasLetter = newPassword.chars().anyMatch(ch -> (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z'));
        boolean hasDigit = newPassword.chars().anyMatch(ch -> ch >= '0' && ch <= '9');
        if (!hasLetter || !hasDigit) {
            throw ApiException.badRequest(40001, "新密码至少需包含字母和数字");
        }
    }
}
