package com.shine902.entry.service;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 入场单号日序列，使用独立事务分配，避免并发下重复单号。
 */
@Service
public class SequenceService {

    private final JdbcTemplate jdbcTemplate;

    public SequenceService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public long next(String dayKey) {
        int updated = jdbcTemplate.update(
                "UPDATE entry_id_sequence SET seq = seq + 1 WHERE day_key = ?", dayKey);
        if (updated == 0) {
            try {
                jdbcTemplate.update("INSERT INTO entry_id_sequence (day_key, seq) VALUES (?, 1)", dayKey);
            } catch (DuplicateKeyException ex) {
                jdbcTemplate.update("UPDATE entry_id_sequence SET seq = seq + 1 WHERE day_key = ?", dayKey);
            }
        }
        Integer seq = jdbcTemplate.queryForObject(
                "SELECT seq FROM entry_id_sequence WHERE day_key = ?", Integer.class, dayKey);
        return seq == null ? 1L : seq.longValue();
    }
}
