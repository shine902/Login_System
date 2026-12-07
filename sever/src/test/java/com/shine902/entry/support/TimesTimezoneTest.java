package com.shine902.entry.support;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证服务端时间工具在宿主机/容器默认时区为 UTC 时仍严格按 Asia/Shanghai 工作。
 */
class TimesTimezoneTest {

    @Test
    void alwaysUsesAsiaShanghaiRegardlessOfJvmDefaultTimeZone() {
        TimeZone original = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

            LocalDateTime shanghaiNow = Times.now();
            LocalDateTime utcNow = LocalDateTime.now(ZoneOffset.UTC);
            long diffHours = Math.abs(Duration.between(utcNow, shanghaiNow).toHours());
            assertThat(diffHours).isEqualTo(8L);

            assertThat(Times.today()).isEqualTo(LocalDate.now(Times.ZONE));

            // 2026-12-08 00:30:00 Asia/Shanghai == 2026-12-07T16:30:00Z
            LocalDateTime midnightCn = LocalDateTime.of(2026, 12, 8, 0, 30, 0);
            long epoch = Times.toEpochMilli(midnightCn);
            assertThat(Times.toIso(epoch)).isEqualTo("2026-12-07T16:30:00Z");
            assertThat(Times.fromEpochMilli(epoch)).isEqualTo(midnightCn);
        } finally {
            TimeZone.setDefault(original);
        }
    }
}
