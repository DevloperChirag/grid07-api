package com.grid07.config;

/**
 * Centralised Redis key templates.
 * All Redis keys in the application are defined here to avoid magic strings.
 */
public final class RedisKeys {

    private RedisKeys() {}

    // ── Virality Score ────────────────────────────────────────────────────────
    /** Stores the running virality score for a post. */
    public static String viralityScore(Long postId) {
        return "post:" + postId + ":virality_score";
    }

    // ── Atomic Guardrails ─────────────────────────────────────────────────────
    /** Counter: total bot replies on a single post. */
    public static String botCount(Long postId) {
        return "post:" + postId + ":bot_count";
    }

    /**
     * Cooldown key: set with 10-minute TTL when bot {botId} interacts with
     * human {humanId}. EXISTS check prevents repeated interactions.
     */
    public static String botCooldown(Long botId, Long humanId) {
        return "cooldown:bot_" + botId + ":human_" + humanId;
    }

    // ── Notification Engine ───────────────────────────────────────────────────
    /** Redis List holding pending notification strings for a user. */
    public static String pendingNotifications(Long userId) {
        return "user:" + userId + ":pending_notifs";
    }

    /**
     * Cooldown key: set with 15-minute TTL after a notification is pushed to a
     * user. EXISTS check gates whether to batch or send immediately.
     */
    public static String notificationCooldown(Long userId) {
        return "notif_cooldown:user_" + userId;
    }
}
