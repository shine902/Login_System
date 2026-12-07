package com.shine902.entry.service;

import com.shine902.entry.common.ApiException;
import com.shine902.entry.config.AppProperties;
import com.shine902.entry.crypto.BlindIndexer;
import com.shine902.entry.crypto.FieldCipher;
import com.shine902.entry.domain.EntryReason;
import com.shine902.entry.domain.EntryRecord;
import com.shine902.entry.dto.EntryCreateRequest;
import com.shine902.entry.dto.EntryCreateResponse;
import com.shine902.entry.dto.EntryIdCardView;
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

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class EntryService {

    private static final String DEFAULT_SOURCE = "wechat-mini-program";
    private static final Set<String> ALLOWED_SOURCES = Set.of(
            DEFAULT_SOURCE, "web", "h5", "load-test"
    );

    private final EntryRecordRepository records;
    private final EntryReasonRepository reasons;
    private final FieldCipher cipher;
    private final BlindIndexer blindIndexer;
    private final SequenceService sequences;
    private final AuditService auditService;
    private final AppProperties properties;

    private static final int MAX_LIST_PAGE_SIZE = 100;
    private static final int DEFAULT_EXPORT_PAGE_SIZE = 1000;
    private static final int MAX_EXPORT_PAGE_SIZE = 1000;
    private static final long SUMMARY_TTL_MILLIS = 5000;
    private volatile EntrySummary cachedSummary;
    private volatile long summaryCachedAt;

    public EntryService(EntryRecordRepository records,
                        EntryReasonRepository reasons,
                        FieldCipher cipher,
                        BlindIndexer blindIndexer,
                        SequenceService sequences,
                        AuditService auditService,
                        AppProperties properties) {
        this.records = records;
        this.reasons = reasons;
        this.cipher = cipher;
        this.blindIndexer = blindIndexer;
        this.sequences = sequences;
        this.auditService = auditService;
        this.properties = properties;
    }

    @Transactional
    public EntryCreateResponse create(EntryCreateRequest request) {
        String name = sanitizeName(request.name());
        if (name.isEmpty() || name.length() > 30) {
            throw ApiException.badRequest(40001, "姓名长度需在 1-30 个字符之间");
        }

        String idCardNo = IdCardValidator.normalize(request.idCardNo());
        if (!IdCardValidator.isValid(idCardNo)) {
            throw ApiException.badRequest(40003, "身份证号格式不正确");
        }

        // 强制校验启用中的入场事由，禁止仅凭客户端 reasonName 绕过字典管理
        if (request.reasonId() == null) {
            throw ApiException.badRequest(40004, "请选择入场事由");
        }
        EntryReason reason = reasons.findById(request.reasonId())
                .orElseThrow(() -> ApiException.badRequest(40004, "入场事由不存在或已停用"));
        if (!reason.isEnabled()) {
            throw ApiException.badRequest(40004, "入场事由不存在或已停用");
        }
        String reasonName = reason.getName();

        // 入场时间一律以服务端权威时间为准，忽略客户端传入时间，防止伪造日期与刷爆发号序列
        LocalDateTime now = Times.now();
        LocalDateTime entryTime = now;
        long entryTimestamp = Times.toEpochMilli(entryTime);

        String idCardHash = blindIndexer.index(idCardNo);
        Duration duplicateWindow = properties.getEntry().getDuplicateWindow();
        if (duplicateWindow != null && !duplicateWindow.isZero() && !duplicateWindow.isNegative()) {
            LocalDateTime since = now.minus(duplicateWindow);
            if (records.existsByIdCardHashAndDeletedFalseAndEntryTimeGreaterThanEqual(idCardHash, since)) {
                throw ApiException.conflict(40902, "您刚刚已完成入场登记，请勿重复提交");
            }
        }

        String source = normalizeSource(request.source());

        String dayKey = Times.DAY_KEY.format(entryTime);
        long seq = sequences.next(dayKey);
        String entryId = "E" + dayKey + String.format(Locale.ROOT, "%04d", seq);

        EntryRecord record = new EntryRecord();
        record.setEntryId(entryId);
        record.setName(name);
        record.setIdCardCipher(cipher.encrypt(idCardNo));
        record.setIdCardHash(idCardHash);
        record.setIdCardSuffix(IdCardValidator.suffix(idCardNo));
        record.setIdCardMask(IdCardValidator.mask(idCardNo));
        record.setReasonId(reason.getId());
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
        if (pageSize < 1 || pageSize > MAX_LIST_PAGE_SIZE) {
            throw ApiException.badRequest(40001, "每页数量需在 1-" + MAX_LIST_PAGE_SIZE + " 之间");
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

        // 列表默认仅下发脱敏身份证号，避免整页明文随网络批量暴露
        List<EntryView> items = pageResult.getContent().stream()
                .map(this::toMaskedView)
                .toList();

        return new EntryPageView(items, pageResult.getTotalElements(), page, pageSize, summary());
    }

    @Transactional
    public EntryIdCardView revealIdCard(String entryId, String ip) {
        EntryRecord record = records.findByEntryIdAndDeletedFalse(entryId)
                .orElseThrow(() -> ApiException.notFound(40401, "入场记录不存在或已删除"));

        String plainIdCard = cipher.decrypt(record.getIdCardCipher());
        auditService.record("ENTRY_VIEW_ID_CARD", "ENTRY", entryId,
                "查看入场记录明文身份证号：" + record.getName(), ip);
        return new EntryIdCardView(entryId, plainIdCard);
    }

    @Transactional
    public EntryPageView exportBatch(Integer pageParam, Integer pageSizeParam, String search,
                                     String dateFrom, String dateTo, String ip) {
        int page = pageParam == null ? 1 : pageParam;
        int pageSize = pageSizeParam == null ? DEFAULT_EXPORT_PAGE_SIZE : pageSizeParam;
        if (page < 1) {
            throw ApiException.badRequest(40001, "页码必须大于 0");
        }
        if (pageSize < 1 || pageSize > MAX_EXPORT_PAGE_SIZE) {
            throw ApiException.badRequest(40001, "导出单批数量需在 1-" + MAX_EXPORT_PAGE_SIZE + " 之间");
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

        long total = pageResult.getTotalElements();
        long maxExportRows = Math.max(1L, properties.getEntry().getMaxExportRows());
        if (total > maxExportRows) {
            throw ApiException.badRequest(40007,
                    "符合条件的记录共 " + total + " 条，超过单次导出上限 " + maxExportRows + " 条，请缩小日期范围后分批导出");
        }

        if (page == 1) {
            auditService.record("ENTRY_EXPORT", "ENTRY", null,
                    "导出入场记录（共 " + total + " 条，筛选：" + describeFilters(term, dateFrom, dateTo) + "）", ip);
        }

        List<EntryView> items = pageResult.getContent().stream()
                .map(this::toPlainView)
                .toList();

        return new EntryPageView(items, total, page, pageSize, null);
    }

    @Transactional
    public String delete(String entryId, String ip) {
        EntryRecord record = records.findByEntryIdAndDeletedFalse(entryId)
                .orElseThrow(() -> ApiException.notFound(40401, "入场记录不存在或已删除"));

        LocalDateTime now = Times.now();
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

                if (term.matches("[0-9Xx\\s-]+")) {
                    String normalizedId = IdCardValidator.normalize(term);
                    if (normalizedId.length() == 18 || normalizedId.length() == 15) {
                        searchPredicates.add(cb.equal(root.get("idCardHash"), blindIndexer.index(normalizedId)));
                    } else if (normalizedId.matches("\\d{3}[\\dX]")) {
                        searchPredicates.add(cb.equal(root.get("idCardSuffix"), normalizedId));
                    }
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
            LocalDateTime todayStart = Times.today().atStartOfDay();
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

    private EntryView toMaskedView(EntryRecord record) {
        return toView(record, record.getIdCardMask());
    }

    private EntryView toPlainView(EntryRecord record) {
        return toView(record, cipher.decrypt(record.getIdCardCipher()));
    }

    private EntryView toView(EntryRecord record, String idCardNo) {
        return new EntryView(
                record.getEntryId(),
                record.getName(),
                idCardNo,
                record.getReasonId(),
                record.getReasonName(),
                Times.format(record.getEntryTime()),
                record.getEntryTimestamp(),
                record.getEntryTimeIso(),
                record.getSource(),
                record.getCreatedAt().atZone(Times.ZONE).toInstant().toString()
        );
    }

    private static String describeFilters(String term, String dateFrom, String dateTo) {
        List<String> parts = new ArrayList<>();
        if (dateFrom != null && !dateFrom.isBlank()) {
            parts.add("from=" + dateFrom.trim());
        }
        if (dateTo != null && !dateTo.isBlank()) {
            parts.add("to=" + dateTo.trim());
        }
        if (term != null) {
            // 审计日志不记录完整身份证号明文
            String normalized = IdCardValidator.normalize(term);
            if (term.matches("[0-9Xx\\s-]+") && (normalized.length() == 18 || normalized.length() == 15)) {
                parts.add("search=" + IdCardValidator.mask(normalized));
            } else {
                parts.add("search=" + term);
            }
        }
        return parts.isEmpty() ? "全部" : String.join(", ", parts);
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

    private static String sanitizeName(String value) {
        if (value == null) {
            return "";
        }
        return value.replaceAll("[\\p{Cntrl}]", "").trim();
    }

    private static String normalizeSource(String value) {
        String trimmed = trimToNull(value);
        if (trimmed == null) {
            return DEFAULT_SOURCE;
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        return ALLOWED_SOURCES.contains(lower) ? lower : DEFAULT_SOURCE;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}