package com.grid07;

import com.grid07.config.RedisKeys;
import com.grid07.service.GuardrailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.RedisTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Concurrency test: 200 threads attempt to add bot comments to a single post.
 * Exactly 100 should succeed; the remaining 100 must be rejected.
 *
 * This test requires a running Redis instance (integration test).
 * Run with: mvn test -Dtest=HorizontalCapConcurrencyTest
 */
@SpringBootTest
class HorizontalCapConcurrencyTest {

    @Autowired
    private GuardrailService guardrailService;

    @Autowired
    private RedisTemplate<String, String> redisTemplate;

    private static final Long POST_ID  = 99999L;
    private static final int  THREADS  = 200;

    @BeforeEach
    void clearRedis() {
        redisTemplate.delete(RedisKeys.botCount(POST_ID));
        // Clear any existing cooldown keys for bots 1-200 vs human 1
        for (long i = 1; i <= THREADS; i++) {
            redisTemplate.delete(RedisKeys.botCooldown(i, 1L));
        }
    }

    @Test
    @DisplayName("Exactly 100 of 200 concurrent bot-comment requests should be allowed")
    void horizontalCapIsExactly100UnderHighConcurrency() throws InterruptedException {
        AtomicInteger allowed = new AtomicInteger(0);
        AtomicInteger denied  = new AtomicInteger(0);

        ExecutorService pool  = Executors.newFixedThreadPool(THREADS);
        CountDownLatch  latch = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();

        // Each thread uses a unique botId (1-200) so cooldown keys don't conflict
        for (int i = 1; i <= THREADS; i++) {
            final long botId = i;
            futures.add(pool.submit(() -> {
                try {
                    latch.await(); // All threads start simultaneously
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                GuardrailService.GuardrailResult result =
                        guardrailService.checkAndReserveBotSlot(POST_ID, botId, 1L, 1);
                if (result.allowed()) {
                    allowed.incrementAndGet();
                } else {
                    denied.incrementAndGet();
                }
            }));
        }

        latch.countDown(); // Release all threads at once
        pool.shutdown();
        pool.awaitTermination(30, TimeUnit.SECONDS);

        System.out.println("Allowed: " + allowed.get());
        System.out.println("Denied : " + denied.get());

        assertThat(allowed.get()).isEqualTo(100);
        assertThat(denied.get()).isEqualTo(100);
    }
}
