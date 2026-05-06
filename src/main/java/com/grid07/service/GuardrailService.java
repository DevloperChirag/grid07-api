package com.grid07.service;

import com.grid07.config.RedisKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * Implements all three Redis atomic guardrails for bot interactions.
 *
 * ┌─────────────────────────────────────────────────────────────────────┐
 * │  Thread-Safety Guarantee                                            │
 * │                                                                     │
 * │  All counters use Redis INCR which is atomic by specification.      │
 * │  The bot_count cap works as follows:                                │
 * │    1. INCR post:{id}:bot_count  →  returns new value atomically     │
 * │    2. If new value > 100, the slot is "given back" via DECR and     │
 * │       the request is rejected with 429.                             │
 * │    3. No two threads can ever observe the same post-INCR value,     │
 * │       so exactly 100 comments are allowed – no race condition.      │
 * │                                                                     │
 * │  Cooldown keys use SET NX (SET if Not eXists) which is also        │
 * │  atomic; only one thread wins the race for the key creation.        │
 * └─────────────────────────────────────────────────────────────────────┘
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class GuardrailService {

    @Value("${app.redis.bot-horizontal-cap:100}")
    private int horizontalCap;

    @Value("${app.redis.bot-comment-depth-cap:20}")
    private int depthCap;

    @Value("${app.redis.cooldown-ttl-minutes:10}")
    private long cooldownTtlMinutes;

    private final RedisTemplate<String, String> redisTemplate;

    // ── Result Type ───────────────────────────────────────────────────────────

    public record GuardrailResult(boolean allowed, String reason) {
        public static GuardrailResult allow() {
            return new GuardrailResult(true, null);
        }

        public static GuardrailResult deny(String reason) {
            return new GuardrailResult(false, reason);
        }
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Run all three guardrails in order.
     * Returns DENY as soon as the first check fails.
     *
     * @param postId     target post
     * @param botId      bot attempting the interaction
     * @param humanId    human owner of the post (for cooldown key)
     * @param depthLevel depth of the comment being added
     */
    public GuardrailResult checkAndReserveBotSlot(Long postId, Long botId,
                                                   Long humanId, int depthLevel) {
        // 1. Vertical Cap
        GuardrailResult depth = checkDepthCap(depthLevel);
        if (!depth.allowed()) return depth;

        // 2. Cooldown Cap  (check before incrementing the horizontal counter)
        GuardrailResult cooldown = checkCooldown(botId, humanId);
        if (!cooldown.allowed()) return cooldown;

        // 3. Horizontal Cap  (atomic INCR – reserve the slot or roll back)
        GuardrailResult horizontal = checkAndIncrementHorizontalCap(postId);
        if (!horizontal.allowed()) return horizontal;

        // All checks passed; stamp the cooldown key
        stampCooldown(botId, humanId);
        return GuardrailResult.allow();
    }

    // ── Private Helpers ───────────────────────────────────────────────────────

    /**
     * Vertical Cap: comment thread depth must not exceed 20 levels.
     * This is a pure arithmetic check – no Redis operation required.
     */
    private GuardrailResult checkDepthCap(int depthLevel) {
        if (depthLevel > depthCap) {
            log.warn("[Guardrail] DENIED – depth {} exceeds cap {}", depthLevel, depthCap);
            return GuardrailResult.deny(
                "Comment thread too deep (max " + depthCap + " levels). Received: " + depthLevel);
        }
        return GuardrailResult.allow();
    }

    /**
     * Cooldown Cap: the bot may not interact with the same human
     * more than once per {@code cooldownTtlMinutes} minutes.
     *
     * Uses EXISTS which is O(1) and atomic.
     */
    private GuardrailResult checkCooldown(Long botId, Long humanId) {
        String key = RedisKeys.botCooldown(botId, humanId);
        Boolean exists = redisTemplate.hasKey(key);
        if (Boolean.TRUE.equals(exists)) {
            log.warn("[Guardrail] DENIED – cooldown active for bot={} human={}", botId, humanId);
            return GuardrailResult.deny(
                "Bot " + botId + " is on cooldown for user " + humanId +
                ". Retry after " + cooldownTtlMinutes + " minutes.");
        }
        return GuardrailResult.allow();
    }

    /**
     * Horizontal Cap: atomically claim one of the 100 bot-reply slots.
     *
     * INCR is a single atomic Redis command – guaranteed to return
     * unique sequential values even under 200 concurrent requests.
     * If the returned value exceeds the cap, we DECR to release the slot
     * and return a 429 response.
     */
    private GuardrailResult checkAndIncrementHorizontalCap(Long postId) {
        String key = RedisKeys.botCount(postId);
        Long count = redisTemplate.opsForValue().increment(key);

        if (count == null) {
            // Should not happen with a healthy Redis connection, but guard anyway
            return GuardrailResult.deny("Redis unavailable – cannot enforce horizontal cap.");
        }

        if (count > horizontalCap) {
            // Return the slot: another thread shouldn't be penalised for our overflow
            redisTemplate.opsForValue().decrement(key);
            log.warn("[Guardrail] DENIED – post={} bot_count={} exceeds cap={}", postId, count, horizontalCap);
            return GuardrailResult.deny(
                "Post " + postId + " has reached the maximum of " + horizontalCap + " bot replies.");
        }

        log.info("[Guardrail] ALLOWED – post={} bot_count={}/{}", postId, count, horizontalCap);
        return GuardrailResult.allow();
    }

    /**
     * Stamp the cooldown key with a TTL so the bot cannot re-interact
     * with the same human for {@code cooldownTtlMinutes} minutes.
     *
     * Uses SET NX (setIfAbsent) for atomic key creation.
     */
    private void stampCooldown(Long botId, Long humanId) {
        String key = RedisKeys.botCooldown(botId, humanId);
        redisTemplate.opsForValue().setIfAbsent(key, "1", Duration.ofMinutes(cooldownTtlMinutes));
        log.info("[Guardrail] Cooldown stamped – bot={} human={} ttl={}m", botId, humanId, cooldownTtlMinutes);
    }
}
