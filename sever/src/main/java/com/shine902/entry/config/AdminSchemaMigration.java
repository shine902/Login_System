package com.shine902.entry.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.Statement;

/**
 * 幂等表结构兼容检查：对升级前已建好的 MySQL 旧表自动补齐 admin_user.token_version 列。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AdminSchemaMigration implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminSchemaMigration.class);

    private final DataSource dataSource;

    public AdminSchemaMigration(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            if (!hasColumn(connection, "admin_user", "token_version")) {
                try (Statement stmt = connection.createStatement()) {
                    stmt.execute("ALTER TABLE admin_user ADD COLUMN token_version INT NOT NULL DEFAULT 0");
                }
                log.info("已为旧版 admin_user 表自动补充 token_version 列");
            }
        }
    }

    private static boolean hasColumn(Connection connection, String table, String column) throws Exception {
        DatabaseMetaData meta = connection.getMetaData();
        String catalog = connection.getCatalog();
        String schema = connection.getSchema();
        return exists(meta, catalog, schema, table, column)
                || exists(meta, catalog, schema, table.toUpperCase(), column.toUpperCase());
    }

    private static boolean exists(DatabaseMetaData meta, String catalog, String schema,
                                  String table, String column) throws Exception {
        try (ResultSet rs = meta.getColumns(catalog, schema, table, column)) {
            return rs.next();
        }
    }
}
