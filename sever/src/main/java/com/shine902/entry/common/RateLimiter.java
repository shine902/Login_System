package com.shine902.entry.common;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 单实例内存滑动窗口限流，用于登录与公开接口防刷。
 */
@Component
public class RateLimiter {

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    private static final class Bucket {
        final Deque<Long> timestamps = new ArrayDeque<>();
        volatile long windowMillis;

        Bucket(long windowMillis) {
            this.windowMillis = windowMillis;
        }
    }

    public boolean tryAcquire(String key, int limit, Duration window) {
        long now = System.currentTimeMillis();
        long windowMillis = window.toMillis();
        Bucket bucket = buckets.computeIfAbsent(key, k -> new Bucket(windowMillis));
        synchronized (bucket) {
            bucket.windowMillis = windowMillis;
            while (!bucket.timestamps.isEmpty() && now - bucket.timestamps.peekFirst() >= windowMillis) {
                bucket.timestamps.pollFirst();
            }
            if (bucket.timestamps.size() >= limit) {
                return false;
            }
            bucket.timestamps.addLast(now);
        }
        if (buckets.size() > 10_000) {
            buckets.entrySet().removeIf(entry -> {
                Bucket value = entry.getValue();
                synchronized (value) {
                    return value.timestamps.isEmpty()
                            || now - value.timestamps.peekLast() >= value.windowMillis;
                }
            });
        }
        return true;
    }

    public void check(String key, int limit, Duration window, String message) {
        if (!tryAcquire(key, limit, window)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, 42901, message);
        }
    }
}
