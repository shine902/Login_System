package com.shine902.entry.service;

import com.shine902.entry.dto.EntryCreateRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 并发提交回归测试：确保日序列分配不会因为连接池饥饿而卡死，且单号不重复。
 */
@SpringBootTest
@ActiveProfiles("test")
class EntryConcurrencyTest {

    private static final int THREADS = 16;
    private static final int PER_THREAD = 5;

    @Autowired
    private EntryService entryService;

    @Test
    void concurrentSubmissionsProduceUniqueEntryIds() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        List<Callable<String>> tasks = new ArrayList<>();
        for (int i = 0; i < THREADS * PER_THREAD; i++) {
            final int index = i;
            tasks.add(() -> entryService.create(new EntryCreateRequest(
                    "并发用户" + index,
                    "11010519491231002X",
                    null,
                    null,
                    null,
                    "concurrency-test",
                    1L,
                    null
            )).entryId());
        }

        List<Future<String>> futures = pool.invokeAll(tasks);
        Set<String> ids = new HashSet<>();
        for (Future<String> future : futures) {
            ids.add(future.get());
        }
        pool.shutdown();

        assertThat(ids).hasSize(THREADS * PER_THREAD);
    }
}
