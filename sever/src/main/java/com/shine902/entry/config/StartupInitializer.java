package com.shine902.entry.config;

import com.shine902.entry.domain.AdminUser;
import com.shine902.entry.domain.EntryReason;
import com.shine902.entry.repository.AdminUserRepository;
import com.shine902.entry.repository.EntryReasonRepository;
import com.shine902.entry.security.PasswordHasher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;

@Component
public class StartupInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StartupInitializer.class);
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";

    private final AdminUserRepository adminUsers;
    private final EntryReasonRepository reasons;
    private final PasswordHasher passwordHasher;
    private final AppProperties properties;

    public StartupInitializer(AdminUserRepository adminUsers,
                              EntryReasonRepository reasons,
                              PasswordHasher passwordHasher,
                              AppProperties properties) {
        this.adminUsers = adminUsers;
        this.reasons = reasons;
        this.passwordHasher = passwordHasher;
        this.properties = properties;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        seedAdmin();
        seedReasons();
        String provider = properties.getOcr().getProvider();
        log.info("身份证识别服务模式：{}", provider);
        if ("mock".equalsIgnoreCase(provider)) {
            log.warn("OCR 当前为 mock 模拟模式，仅用于本地联调；上线前请配置腾讯云密钥并设置 OCR_PROVIDER=tencent");
        }
    }

    private void seedAdmin() {
        if (adminUsers.count() > 0) {
            return;
        }
        String username = properties.getAdmin().getUsername();
        String password = properties.getAdmin().getPassword();
        boolean generated = password == null || password.isBlank();
        if (generated) {
            password = randomPassword();
        }

        LocalDateTime now = LocalDateTime.now();
        AdminUser admin = new AdminUser();
        admin.setUsername(username);
        admin.setPasswordHash(passwordHasher.hash(password));
        admin.setDisplayName(properties.getAdmin().getDisplayName());
        admin.setStatus("ACTIVE");
        admin.setCreatedAt(now);
        admin.setUpdatedAt(now);
        adminUsers.save(admin);

        if (generated) {
            log.warn("首次启动已创建管理员账号 [{}]，随机密码为：{}（请立即登录修改并配置 ADMIN_INIT_PASSWORD）",
                    username, password);
        } else {
            log.info("首次启动已创建管理员账号 [{}]", username);
        }
    }

    private void seedReasons() {
        if (reasons.count() > 0) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        List<String[]> defaults = List.of(
                new String[]{"应急局考试", "应急管理局组织的考试入场"},
                new String[]{"外来宾客", "外来宾客来访登记"},
                new String[]{"施工后勤人员", "施工及后勤人员入场"}
        );
        int order = 10;
        for (String[] item : defaults) {
            EntryReason reason = new EntryReason();
            reason.setName(item[0]);
            reason.setDescription(item[1]);
            reason.setSortOrder(order);
            reason.setEnabled(true);
            reason.setCreatedBy("system");
            reason.setUpdatedBy("system");
            reason.setCreatedAt(now);
            reason.setUpdatedAt(now);
            reasons.save(reason);
            order += 10;
        }
        log.info("已初始化 {} 条默认入场事由", defaults.size());
    }

    private static String randomPassword() {
        SecureRandom random = new SecureRandom();
        StringBuilder builder = new StringBuilder(14);
        for (int i = 0; i < 14; i++) {
            builder.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return builder.toString();
    }
}