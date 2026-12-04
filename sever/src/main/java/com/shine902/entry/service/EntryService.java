package com.shine902.entry.service;

import com.shine902.entry.common.ApiException;
import com.shine902.entry.crypto.BlindIndexer;
import com.shine902.entry.crypto.FieldCipher;
import com.shine902.entry.domain.EntryReason;
import com.shine902.entry.domain.EntryRecord;
import com.shine902.entry.dto.EntryCreateRequest;
import com.shine902.entry.dto.EntryCreateResponse;
import com.shine902.entry.dto.EntryPageView;
import com.shine902.entry.dto.EntrySummary;
import com.shine902.entry.dto.EntryView;
import com.shine902.entry.repository.EntryReasonRepository;
import com.shine902.entry.repository.EntryRecordRepository;
import com.shine902.entry.security.AdminContext;
import com.shine902.entry.support.IdCardValidator;
import com.shine902.entry.support.Times;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class EntryService {

    private final EntryRecordRepository records;
    private final EntryReasonRepository reasons;
    private final FieldCipher cipher;
    private final BlindIndexer blindIndexer;
    private final SequenceService sequences;
    private final AuditService auditService;

    private static final long SUMMARY_TTL_MILLIS = 5000;
    private volatile EntrySummary cachedSummary;
    private volatile long summaryCachedAt;

    public EntryService(EntryRecordRepository records,
                        EntryReasonRepository reasons,
                        FieldCipher cipher,
                        BlindIndexer blindIndexer,
                        SequenceService sequences,
                        AuditService auditService) {
        this.records = records;
        this.reasons = reasons;
        this.cipher = cipher;
        this.blindIndexer = blindIndexer;
        this.sequences = sequences;
        this.auditService = auditService;
    }

    @Transactional
    public EntryCreateResponse create(EntryCreateRequest request) {
        String name = request.name() == null ? "" : request.name().trim();
        if (name.isEmpty() || name.length() > 30) {
            throw ApiException.badRequest(40001, "姓名长度需在 1-30 个字符之间");
        }

        String idCardNo = IdCardValidator.normalize(request.idCardNo());
        if (!IdCardValidator.isValid(idCardNo)) {
            throw ApiException.badRequest(40003, "身份证号格式不正确");
        }

        EntryReason reason = null;
        if (request.reasonId() != null) {
            reason = reasons.findById(request.reasonId())
                    .orElseThrow(() -> ApiException.badRequest(40004, "入场事由不存在或已停用"));
            if (!reason.isEnabled()) {
                throw ApiException.badRequest(40004, "入场事由不存在或已停用");
            }
        }
        String reasonName = reason == null ? trimToNull(request.reasonName()) : reason.getName();
        if (reasonName == null) {
            throw ApiException.badRequest(40004, "请选择入场事由");
        }
        if (reasonName.length() > 50) {
            throw ApiException.badRequest(40001, "入场事由不能超过 50 个字符");
        }

        LocalDateTime entryTime;
        long entryTimestamp;
        if (request.entryTime() != null && !request.entryTime().isBlank()) {
            try {
                entryTime = Times.parseDateTime(request.entryTime());
            } catch (DateTimeParseException ex) {
                throw ApiException.badRequest(40005, "入场时间格式应为 yyyy-MM-dd HH:mm:ss");
            }
            entryTimestamp = Times.toEpochMilli(entryTime);
        } else if (request.entryTimestamp() != null && request.entryTimestamp() > 0) {
            entryTimestamp = request.entryTimestamp();
            entryTime = Times.fromEpochMilli(entryTimestamp);
        } else {
            entryTime = LocalDateTime.now(Times.ZONE);
            entryTimestamp = Times.toEpochMilli(entryTime);
        }

        String source = trimToNull(request.source());
        if (source == null) {
            source = "wechat-mini-program";
        }
        if (source.length() > 64) {
            source = source.substring(0, 64);
        }

        String dayKey = Times.DAY_KEY.format(entryTime);
        long seq = sequences.next(dayKey);
        String entryId = "E" + dayKey + String.format(Locale.ROOT, "%04d", seq);

        LocalDateTime now = LocalDateTime.now();
        EntryRecord record = new EntryRecord();
        record.setEntryId(entryId);
        record.setName(name);
        record.setIdCardCipher(cipher.encrypt(idCardNo));
        record.setIdCardHash(blindIndexer.index(idCardNo));
        record.setIdCardSuffix(IdCardValidator.suffix(idCardNo));
        record.setIdCardMask(IdCardValidator.mask(idCardNo));
        record.setReasonId(reason == null ? null : reason.getId());
        record.setReasonName(reasonName);
        record.setEntryTime(entryTime);
        record.setEntryTimestamp(entryTimestamp);
        record.setEntryTimeIso(Times.toIso(entryTimestamp));
        record.setSource(source);
        record.setDeleted(false);
        record.setCreatedAt(now);
        record.setUpdatedAt(now);
        records.save(record);
        invalidateSummary();

        return new EntryCreateResponse(entryId);
    }

    @Transactional(readOnly = true)
    public EntryPageView query(Integer pageParam, Integer pageSizeParam, String search,
                               String dateFrom, String dateTo) {
        int page = pageParam == null ? 1 : pageParam;
        int pageSize = pageSizeParam == null ? 10 : pageSizeParam;
        if (page < 1) {
            throw ApiException.badRequest(40001, "页码必须大于 0");
        }
        if (pageSize < 1 || pageSize > 10000) {
            throw ApiException.badRequest(40001, "每页数量需在 1-10000 之间");
        }

        LocalDateTime from = parseDate(dateFrom, false);
        LocalDateTime to = parseDate(dateTo, true);
        if (from != null && to != null && !from.isBefore(to)) {
            throw ApiException.badRequest(40001, "开始日期不能晚于结束日期");
        }

        String term = trimToNull(search);
        Specification<EntryRecord> specification = buildSpecification(from, to, term);

        Page<EntryRecord> pageResult = records.findAll(specification,
                PageRequest.of(page - 1, pageSize,
                        Sort.by(Sort.Order.desc("entryTime"), Sort.Order.desc("id"))));

        List<EntryView> items = pageResult.getContent().stream()
                .map(this::toView)
                .toList();

        return new EntryPageView(items, pageResult.getTotalElements(), page, pageSize, summary());
    }

    @Transactional
    public String delete(String entryId, String ip) {
        EntryRecord record = records.findByEntryIdAndDeletedFalse(entryId)
                .orElseThrow(() -> ApiException.notFound(40401, "入场记录不存在或已删除"));

        LocalDateTime now = LocalDateTime.now();
        record.setDeleted(true);
        record.setDeletedAt(now);
        record.setDeletedBy(AdminContext.current().username());
        record.setUpdatedAt(now);
        records.save(record);
        invalidateSummary();

        auditService.record("ENTRY_DELETE", "ENTRY", entryId, "删除入场记录：" + record.getName(), ip);
        return entryId;
    }

    private Specification<EntryRecord> buildSpecification(LocalDateTime from, LocalDateTime to, String term) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.isFalse(root.get("deleted")));
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("entryTime"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThan(root.get("entryTime"), to));
            }
            if (term != null) {
                String like = "%" + escapeLike(term) + "%";
                List<Predicate> searchPredicates = new ArrayList<>();
                searchPredicates.add(cb.like(root.get("name"), like, '\\'));

                String normalizedId = IdCardValidator.normalize(term);
                if (normalizedId.length() == 18 || normalizedId.length() == 15) {
                    searchPredicates.add(cb.equal(root.get("idCardHash"), blindIndexer.index(normalizedId)));
                } else if (term.matches("\\d{4}")) {
                    searchPredicates.add(cb.equal(root.get("idCardSuffix"), term));
                }
                predicates.add(cb.or(searchPredicates.toArray(new Predicate[0])));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private EntrySummary summary() {
        long now = System.currentTimeMillis();
        EntrySummary cached = cachedSummary;
        if (cached != null && now - summaryCachedAt < SUMMARY_TTL_MILLIS) {
            return cached;
        }
        synchronized (this) {
            if (cachedSummary != null && System.currentTimeMillis() - summaryCachedAt < SUMMARY_TTL_MILLIS) {
                return cachedSummary;
            }
            LocalDateTime todayStart = LocalDate.now(Times.ZONE).atStartOfDay();
            EntrySummary fresh = new EntrySummary(
                    records.countByDeletedFalse(),
                    records.countByDeletedFalseAndEntryTimeGreaterThanEqual(todayStart),
                    records.countByDeletedFalseAndEntryTimeGreaterThanEqual(todayStart.minusDays(6))
            );
            cachedSummary = fresh;
            summaryCachedAt = System.currentTimeMillis();
            return fresh;
        }
    }

    private void invalidateSummary() {
        summaryCachedAt = 0L;
    }

    private EntryView toView(EntryRecord record) {
        return new EntryView(
                record.getEntryId(),
                record.getName(),
                cipher.decrypt(record.getIdCardCipher()),
                record.getReasonId(),
                record.getReasonName(),
                Times.format(record.getEntryTime()),
                record.getEntryTimestamp(),
                record.getEntryTimeIso(),
                record.getSource(),
                record.getCreatedAt().atZone(Times.ZONE).toInstant().toString()
        );
    }

    private static LocalDateTime parseDate(String value, boolean endOfDayExclusive) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(value.trim(), Times.DATE_ONLY);
            return endOfDayExclusive ? date.plusDays(1).atStartOfDay() : date.atStartOfDay();
        } catch (DateTimeParseException ex) {
            throw ApiException.badRequest(40001, "日期格式应为 yyyy-MM-dd");
        }
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}