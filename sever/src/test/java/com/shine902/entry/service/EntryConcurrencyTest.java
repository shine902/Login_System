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
    private static final int[] WEIGHTS = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
    private static final char[] CHECK_CODES = {'1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'};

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
                    validIdCard(index),
                    null,
                    null,
                    null,
                    "load-test",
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

    private static String validIdCard(int seq) {
        String body = String.format("110105199001%02d%03d", (seq % 28) + 1, (seq % 899) + 100);
        int sum = 0;
        for (int i = 0; i < 17; i++) {
            sum += (body.charAt(i) - '0') * WEIGHTS[i];
        }
        return body + CHECK_CODES[sum % 11];
    }
}
