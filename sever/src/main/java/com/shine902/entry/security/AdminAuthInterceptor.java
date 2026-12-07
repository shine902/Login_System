package com.shine902.entry.security;

import com.shine902.entry.common.ApiException;
import com.shine902.entry.domain.AdminUser;
import com.shine902.entry.repository.AdminUserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class AdminAuthInterceptor implements HandlerInterceptor {

    private static final String BEARER_PREFIX = "Bearer ";

    private final TokenService tokenService;
    private final AdminUserRepository adminUsers;

    public AdminAuthInterceptor(TokenService tokenService, AdminUserRepository adminUsers) {
        this.tokenService = tokenService;
        this.adminUsers = adminUsers;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            throw ApiException.unauthorized("缺少访问令牌，请先登录");
        }
        String token = header.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            throw ApiException.unauthorized("缺少访问令牌，请先登录");
        }
        TokenService.TokenPayload payload = tokenService.parse(token);
        AdminUser admin = adminUsers.findById(payload.adminId())
                .orElseThrow(() -> ApiException.unauthorized("登录已失效，请重新登录"));
        if (!admin.isActive()) {
            throw ApiException.forbidden("账号已停用，请联系系统管理员");
        }
        if (admin.getTokenVersion() != payload.tokenVersion()) {
            throw ApiException.unauthorized("登录状态已失效，请重新登录");
        }
        AdminContext.set(new AdminPrincipal(admin.getId(), admin.getUsername(), admin.getDisplayName()));
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        AdminContext.clear();
    }
}
