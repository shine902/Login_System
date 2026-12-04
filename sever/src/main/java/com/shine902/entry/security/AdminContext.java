package com.shine902.entry.security;

import com.shine902.entry.common.ApiException;

public final class AdminContext {

    private static final ThreadLocal<AdminPrincipal> HOLDER = new ThreadLocal<>();

    private AdminContext() {
    }

    public static void set(AdminPrincipal principal) {
        HOLDER.set(principal);
    }

    public static AdminPrincipal current() {
        AdminPrincipal principal = HOLDER.get();
        if (principal == null) {
            throw ApiException.unauthorized("登录已失效，请重新登录");
        }
        return principal;
    }

    public static void clear() {
        HOLDER.remove();
    }
}
