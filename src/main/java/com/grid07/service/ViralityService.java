package com.grid07.service;

import com.grid07.config.RedisKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Manages the real-time Virality Score stored in Redis.
 *
 * Scoring rules:
 *   Bot Reply     → +1 point
 *   Human Like    → +20 points
 *   Human Comment → +50 points
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ViralityService {

    private static final long BOT_REPLY_POINTS    = 1L;
    private static final long HUMAN_LIKE_POINTS   = 20L;
    private static final long HUMAN_COMMENT_POINTS = 50L;

    private final RedisTemplate<String, String> redisTemplate;

    public long addBotReply(Long postId) {
        return increment(postId, BOT_REPLY_POINTS, "bot reply");
    }

    public long addHumanLike(Long postId) {
        return increment(postId, HUMAN_LIKE_POINTS, "human like");
    }

    public long addHumanComment(Long postId) {
        return increment(postId, HUMAN_COMMENT_POINTS, "human comment");
    }

    public long getScore(Long postId) {
        String raw = redisTemplate.opsForValue().get(RedisKeys.viralityScore(postId));
        return raw == null ? 0L : Long.parseLong(raw);
    }

    // ─────────────────────────────────────────────────────────────────────────

    private long increment(Long postId, long delta, String reason) {
        String key = RedisKeys.viralityScore(postId);
        Long newScore = redisTemplate.opsForValue().increment(key, delta);
        log.info("[Virality] post={} +{} ({}) → total={}", postId, delta, reason, newScore);
        return newScore == null ? 0L : newScore;
    }
}
