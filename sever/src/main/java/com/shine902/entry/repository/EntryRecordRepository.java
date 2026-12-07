package com.shine902.entry.repository;

import com.shine902.entry.domain.EntryRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.LocalDateTime;
import java.util.Optional;

public interface EntryRecordRepository extends JpaRepository<EntryRecord, Long>, JpaSpecificationExecutor<EntryRecord> {

    Optional<EntryRecord> findByEntryIdAndDeletedFalse(String entryId);

    long countByDeletedFalse();

    long countByDeletedFalseAndEntryTimeGreaterThanEqual(LocalDateTime time);

    boolean existsByIdCardHashAndDeletedFalseAndEntryTimeGreaterThanEqual(String idCardHash, LocalDateTime since);

}
