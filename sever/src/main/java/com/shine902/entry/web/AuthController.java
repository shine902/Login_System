package com.shine902.entry.web;

import com.shine902.entry.common.ApiResponse;
import com.shine902.entry.dto.ChangePasswordRequest;
import com.shine902.entry.dto.LoginRequest;
import com.shine902.entry.dto.LoginResponse;
import com.shine902.entry.service.AuthService;
import com.shine902.entry.support.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
public class AuthController {

    private final AuthService authService;
    private final ClientIpResolver clientIpResolver;

    public AuthController(AuthService authService, ClientIpResolver clientIpResolver) {
        this.authService = authService;
        this.clientIpResolver = clientIpResolver;
    }

    @PostMapping("/login")
    public ApiResponse<LoginResponse> login(@Valid @RequestBody LoginRequest request,
                                            HttpServletRequest httpRequest) {
        LoginResponse response = authService.login(request, clientIpResolver.resolve(httpRequest));
        return ApiResponse.ok("登录成功", response);
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(HttpServletRequest httpRequest) {
        authService.logout(clientIpResolver.resolve(httpRequest));
        return ApiResponse.ok("已退出登录", null);
    }

    @PostMapping("/change-password")
    public ApiResponse<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                            HttpServletRequest httpRequest) {
        authService.changePassword(request, clientIpResolver.resolve(httpRequest));
        return ApiResponse.ok("密码修改成功，请使用新密码重新登录", null);
    }
}
