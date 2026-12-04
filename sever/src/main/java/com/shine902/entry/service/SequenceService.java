package com.shine902.entry.service;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * 入场单号日序列。
 *
 * <p>必须在调用方的事务内执行，复用同一个数据库连接：如果另起 REQUIRES_NEW 事务，
 * 高并发下会出现「外层事务占满连接池、内层事务等连接」的池饥饿死锁。</p>
 */
@Service
public class SequenceService {

    private final JdbcTemplate jdbcTemplate;

    public SequenceService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public long next(String dayKey) {
        int updated = jdbcTemplate.update(
                "UPDATE entry_id_sequence SET seq = seq + 1 WHERE day_key = ?", dayKey);
        if (updated == 0) {
            try {
                jdbcTemplate.update("INSERT INTO entry_id_sequence (day_key, seq) VALUES (?, 1)", dayKey);
            } catch (DuplicateKeyException ex) {
                // 当天首条并发插入时可能已被其他事务抢先创建
                jdbcTemplate.update("UPDATE entry_id_sequence SET seq = seq + 1 WHERE day_key = ?", dayKey);
            }
        }
        Integer seq = jdbcTemplate.queryForObject(
                "SELECT seq FROM entry_id_sequence WHERE day_key = ?", Integer.class, dayKey);
        return seq == null ? 1L : seq.longValue();
    }
}
