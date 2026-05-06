package com.grid07.service;

import com.grid07.config.RedisKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * Implements Phase 3: Smart Batching Notification Engine.
 *
 * Flow when a bot interacts with a user's post:
 *   1. Check if user has a 15-minute notification cooldown key.
 *   2a. YES → push notification string to Redis List (batch queue).
 *   2b. NO  → log "Push Notification Sent to User" immediately,
 *             then set a 15-minute cooldown key.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

    @Value("${app.redis.notification-cooldown-minutes:15}")
    private long notificationCooldownMinutes;

    private final StringRedisTemplate stringRedisTemplate;

    /**
     * Called right after a bot successfully passes all guardrails and
     * before the comment is persisted to PostgreSQL.
     *
     * @param botName    display name of the bot (for the notification message)
     * @param userId     ID of the human user who owns the post
     */
    public void handleBotInteractionNotification(String botName, Long userId) {
        String cooldownKey   = RedisKeys.notificationCooldown(userId);
        String pendingKey    = RedisKeys.pendingNotifications(userId);
        String notifMessage  = "Bot " + botName + " replied to your post";

        Boolean cooldownActive = stringRedisTemplate.hasKey(cooldownKey);

        if (Boolean.TRUE.equals(cooldownActive)) {
            // User recently received a notification – queue it for batching
            stringRedisTemplate.opsForList().leftPush(pendingKey, notifMessage);
            log.info("[Notification] Batched for user={}: \"{}\"", userId, notifMessage);
        } else {
            // First interaction in this window – send immediately and set cooldown
            log.info("[Notification] Push Notification Sent to User {} : \"{}\"", userId, notifMessage);
            stringRedisTemplate.opsForValue()
                    .set(cooldownKey, "1", Duration.ofMinutes(notificationCooldownMinutes));
        }
    }
}
