package com.shine902.entry.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "entry_record")
public class EntryRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "entry_id", nullable = false, length = 32, unique = true)
    private String entryId;

    @Column(nullable = false, length = 64)
    private String name;

    @Column(name = "id_card_cipher", nullable = false, length = 512)
    private String idCardCipher;

    @Column(name = "id_card_hash", nullable = false, length = 64)
    private String idCardHash;

    @Column(name = "id_card_suffix", nullable = false, length = 4)
    private String idCardSuffix;

    @Column(name = "id_card_mask", nullable = false, length = 32)
    private String idCardMask;

    @Column(name = "reason_id")
    private Long reasonId;

    @Column(name = "reason_name", nullable = false, length = 50)
    private String reasonName;

    @Column(name = "entry_time", nullable = false)
    private LocalDateTime entryTime;

    @Column(name = "entry_timestamp", nullable = false)
    private long entryTimestamp;

    @Column(name = "entry_time_iso", nullable = false, length = 40)
    private String entryTimeIso;

    @Column(nullable = false, length = 64)
    private String source;

    @Column(nullable = false)
    private boolean deleted;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @Column(name = "deleted_by", length = 64)
    private String deletedBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getEntryId() { return entryId; }
    public void setEntryId(String entryId) { this.entryId = entryId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getIdCardCipher() { return idCardCipher; }
    public void setIdCardCipher(String idCardCipher) { this.idCardCipher = idCardCipher; }
    public String getIdCardHash() { return idCardHash; }
    public void setIdCardHash(String idCardHash) { this.idCardHash = idCardHash; }
    public String getIdCardSuffix() { return idCardSuffix; }
    public void setIdCardSuffix(String idCardSuffix) { this.idCardSuffix = idCardSuffix; }
    public String getIdCardMask() { return idCardMask; }
    public void setIdCardMask(String idCardMask) { this.idCardMask = idCardMask; }
    public Long getReasonId() { return reasonId; }
    public void setReasonId(Long reasonId) { this.reasonId = reasonId; }
    public String getReasonName() { return reasonName; }
    public void setReasonName(String reasonName) { this.reasonName = reasonName; }
    public LocalDateTime getEntryTime() { return entryTime; }
    public void setEntryTime(LocalDateTime entryTime) { this.entryTime = entryTime; }
    public long getEntryTimestamp() { return entryTimestamp; }
    public void setEntryTimestamp(long entryTimestamp) { this.entryTimestamp = entryTimestamp; }
    public String getEntryTimeIso() { return entryTimeIso; }
    public void setEntryTimeIso(String entryTimeIso) { this.entryTimeIso = entryTimeIso; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public boolean isDeleted() { return deleted; }
    public void setDeleted(boolean deleted) { this.deleted = deleted; }
    public LocalDateTime getDeletedAt() { return deletedAt; }
    public void setDeletedAt(LocalDateTime deletedAt) { this.deletedAt = deletedAt; }
    public String getDeletedBy() { return deletedBy; }
    public void setDeletedBy(String deletedBy) { this.deletedBy = deletedBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
