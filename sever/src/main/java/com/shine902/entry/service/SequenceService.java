package com.shine902.entry.service;

import com.shine902.entry.common.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 入场单号日序列：分段发号。
 *
 * <p>每次从数据库一次性领取 100 个号缓存到内存，普通请求不再访问序列表，
 * 把「每写一条记录锁一次行」降到「每 100 条锁一次行」。</p>
 *
 * <p>领号使用独立的 JDBC 连接并立即提交，不占用业务连接池，也不会因为业务事务回滚而丢号。
 * 进程重启或异常退出会产生号段空洞，这是可接受的（单号只要求唯一）。</p>
 */
@Service
public class SequenceService {

    private static final Logger log = LoggerFactory.getLogger(SequenceService.class);
    private static final int BLOCK_SIZE = 100;

    private final Map<String, Segment> segments = new ConcurrentHashMap<>();
    private final String url;
    private final String username;
    private final String password;

    public SequenceService(DataSourceProperties properties) {
        this.url = properties.getUrl();
        this.username = properties.getUsername();
        this.password = properties.getPassword();
    }

    public long next(String dayKey) {
        Segment segment = segments.computeIfAbsent(dayKey, key -> new Segment());
        return segment.next(dayKey);
    }

    private final class Segment {

        private long cursor = 1;
        private long limit = 0;

        synchronized long next(String dayKey) {
            if (cursor > limit) {
                long start = allocate(dayKey);
                cursor = start;
                limit = start + BLOCK_SIZE - 1;
            }
            return cursor++;
        }
    }

    private long allocate(String dayKey) {
        try (Connection connection = DriverManager.getConnection(url, username, password)) {
            connection.setAutoCommit(false);
            try {
                long newSeq = bump(connection, dayKey, BLOCK_SIZE);
                long start = newSeq - BLOCK_SIZE + 1;
                connection.commit();
                return start;
            } catch (SQLException ex) {
                connection.rollback();
                throw ex;
            }
        } catch (SQLException ex) {
            log.error("分配入场单号失败", ex);
            throw ApiException.internal("入场单号生成失败，请稍后重试");
        }
    }

    private long bump(Connection connection, String dayKey, int block) throws SQLException {
        int updated;
        try (PreparedStatement update = connection.prepareStatement(
                "UPDATE entry_id_sequence SET seq = seq + ? WHERE day_key = ?")) {
            update.setInt(1, block);
            update.setString(2, dayKey);
            updated = update.executeUpdate();
        }

        if (updated == 0) {
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO entry_id_sequence (day_key, seq) VALUES (?, ?)")) {
                insert.setString(1, dayKey);
                insert.setInt(2, block);
                insert.executeUpdate();
            } catch (SQLException ex) {
                // 当天首条并发领取时可能已被其他实例抢先创建，回滚后改为累加
                connection.rollback();
                try (PreparedStatement retry = connection.prepareStatement(
                        "UPDATE entry_id_sequence SET seq = seq + ? WHERE day_key = ?")) {
                    retry.setInt(1, block);
                    retry.setString(2, dayKey);
                    retry.executeUpdate();
                }
            }
        }

        try (PreparedStatement select = connection.prepareStatement(
                "SELECT seq FROM entry_id_sequence WHERE day_key = ?")) {
            select.setString(1, dayKey);
            try (ResultSet resultSet = select.executeQuery()) {
                if (!resultSet.next()) {
                    throw new SQLException("sequence row missing");
                }
                return resultSet.getLong(1);
            }
        }
    }
}