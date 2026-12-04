package com.shine902.entry.repository;

import com.shine902.entry.domain.EntryReason;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface EntryReasonRepository extends JpaRepository<EntryReason, Long> {

    List<EntryReason> findAllByOrderBySortOrderAscIdAsc();

    List<EntryReason> findByEnabledTrueOrderBySortOrderAscIdAsc();

    Optional<EntryReason> findByName(String name);

    boolean existsByName(String name);

    boolean existsByNameAndIdNot(String name, Long id);
}
