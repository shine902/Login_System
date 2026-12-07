package com.shine902.entry;

import com.shine902.entry.support.Times;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

import java.util.TimeZone;

@SpringBootApplication
@ConfigurationPropertiesScan
public class EntryServerApplication {

    public static void main(String[] args) {
        // 统一 JVM 默认时区为 Asia/Shanghai，避免部署在 UTC 容器中时日志与数据库时间错位 8 小时
        TimeZone.setDefault(TimeZone.getTimeZone(Times.ZONE));
        SpringApplication.run(EntryServerApplication.class, args);
    }
}
