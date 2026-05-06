package com.grid07.service;

import com.grid07.config.RedisKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/**
 * Phase 3 – CRON Sweeper.
 *
 * Runs every 5 minutes (simulating the 15-minute production window).
 * For each user with pending notifications:
 *   1. Pop all pending messages atomically using LRANGE + DEL.
 *   2. Count the messages.
 *   3. Log a summarised notification to the console.
 *   4. Delete the Redis list.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class NotificationSweeper {

    private static final String PENDING_NOTIF_PATTERN = "user:*:pending_notifs";

    private final StringRedisTemplate stringRedisTemplate;

    /**
     * Runs every 5 minutes.
     * Cron expression: second minute hour dayOfMonth month dayOfWeek
     */
    @Scheduled(cron = "0 */5 * * * *")
    public void sweepPendingNotifications() {
        log.info("[Sweeper] Starting scheduled notification sweep...");

        Set<String> keys = stringRedisTemplate.keys(PENDING_NOTIF_PATTERN);
        if (keys == null || keys.isEmpty()) {
            log.info("[Sweeper] No pending notifications found.");
            return;
        }

        for (String key : keys) {
            processPendingList(key);
        }

        log.info("[Sweeper] Sweep complete. Processed {} user queue(s).", keys.size());
    }

    // ─────────────────────────────────────────────────────────────────────────

    private void processPendingList(String pendingKey) {
        // Extract userId from key pattern "user:{id}:pending_notifs"
        String userId = extractUserId(pendingKey);

        // LRANGE 0 -1 fetches the entire list non-destructively
        List<String> messages = stringRedisTemplate.opsForList().range(pendingKey, 0, -1);

        if (messages == null || messages.isEmpty()) {
            return;
        }

        // DEL atomically clears the list – prevents double-processing
        stringRedisTemplate.delete(pendingKey);

        int total = messages.size();
        String firstMessage = messages.get(0);

        // Extract the bot name from the first notification message (format: "Bot X replied to your post")
        String firstBotName = extractBotName(firstMessage);

        if (total == 1) {
            log.info("[Notification] Summarised Push Notification for user={}: \"{}\"",
                    userId, firstMessage);
        } else {
            log.info("[Notification] Summarised Push Notification for user={}: " +
                     "\"Bot {} and [{}] others interacted with your posts.\"",
                    userId, firstBotName, total - 1);
        }
    }

    private String extractUserId(String key) {
        // key = "user:{id}:pending_notifs"
        String[] parts = key.split(":");
        return parts.length >= 2 ? parts[1] : "unknown";
    }

    private String extractBotName(String message) {
        // message = "Bot X replied to your post"
        if (message != null && message.startsWith("Bot ")) {
            String[] parts = message.split(" ");
            return parts.length >= 2 ? parts[1] : "Unknown";
        }
        return "Unknown";
    }
}
