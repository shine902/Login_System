package com.shine902.entry.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 单号日序列，实际读写由 {@code SequenceService} 通过 JdbcTemplate 完成。
 */
@Entity
@Table(name = "entry_id_sequence")
public class EntryIdSequence {

    @Id
    @Column(name = "day_key", length = 8)
    private String dayKey;

    @Column(nullable = false)
    private int seq;

    public String getDayKey() {
        return dayKey;
    }

    public void setDayKey(String dayKey) {
        this.dayKey = dayKey;
    }

    public int getSeq() {
        return seq;
    }

    public void setSeq(int seq) {
        this.seq = seq;
    }
}
