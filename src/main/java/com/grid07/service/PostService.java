package com.grid07.service;

import com.grid07.dto.CreateCommentRequest;
import com.grid07.dto.CreatePostRequest;
import com.grid07.entity.*;
import com.grid07.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orchestrates post creation, commenting, and liking.
 *
 * Data-integrity rule: database writes only happen AFTER all Redis
 * guardrails have been satisfied. If Redis rejects the action, no
 * SQL transaction is opened.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PostService {

    private final PostRepository     postRepository;
    private final CommentRepository  commentRepository;
    private final LikeRepository     likeRepository;
    private final BotRepository      botRepository;
    private final UserRepository     userRepository;

    private final GuardrailService   guardrailService;
    private final ViralityService    viralityService;
    private final NotificationService notificationService;

    // ── Create Post ───────────────────────────────────────────────────────────

    @Transactional
    public Post createPost(CreatePostRequest req) {
        Post post = Post.builder()
                .authorId(req.getAuthorId())
                .authorType(req.getAuthorType())
                .content(req.getContent())
                .build();
        return postRepository.save(post);
    }

    // ── Add Comment ───────────────────────────────────────────────────────────

    /**
     * Adds a comment to a post, enforcing all Redis guardrails for bot authors.
     *
     * @return the persisted Comment
     * @throws GuardrailException if any Redis guardrail rejects the request
     */
    @Transactional
    public Comment addComment(Long postId, CreateCommentRequest req) {
        Post post = postRepository.findById(postId)
                .orElseThrow(() -> new ResourceNotFoundException("Post not found: " + postId));

        if (req.getAuthorType() == Post.AuthorType.BOT) {
            handleBotCommentGuardrails(postId, req);
        } else {
            // Human comment: update virality score
            viralityService.addHumanComment(postId);
        }

        Comment comment = Comment.builder()
                .postId(postId)
                .authorId(req.getAuthorId())
                .authorType(req.getAuthorType())
                .content(req.getContent())
                .depthLevel(req.getDepthLevel())
                .build();

        return commentRepository.save(comment);
    }

    // ── Like Post ─────────────────────────────────────────────────────────────

    @Transactional
    public boolean likePost(Long postId, Long userId) {
        postRepository.findById(postId)
                .orElseThrow(() -> new ResourceNotFoundException("Post not found: " + postId));

        if (likeRepository.existsByPostIdAndUserId(postId, userId)) {
            log.info("[Like] user={} already liked post={}", userId, postId);
            return false; // idempotent – already liked
        }

        likeRepository.save(Like.builder().postId(postId).userId(userId).build());
        viralityService.addHumanLike(postId);
        return true;
    }

    // ── Private Helpers ───────────────────────────────────────────────────────

    private void handleBotCommentGuardrails(Long postId, CreateCommentRequest req) {
        Long botId    = req.getAuthorId();
        Long humanId  = req.getTargetUserId();

        if (humanId == null) {
            throw new IllegalArgumentException("targetUserId is required for bot comments");
        }

        // Run all three guardrails; throws 429 on first failure
        GuardrailService.GuardrailResult result =
                guardrailService.checkAndReserveBotSlot(postId, botId, humanId, req.getDepthLevel());

        if (!result.allowed()) {
            throw new GuardrailException(result.reason());
        }

        // Guardrails passed – update virality and handle notifications
        viralityService.addBotReply(postId);

        String botName = botRepository.findById(botId)
                .map(Bot::getName)
                .orElse("Bot#" + botId);

        notificationService.handleBotInteractionNotification(botName, humanId);
    }

    // ── Exception Types ───────────────────────────────────────────────────────

    public static class GuardrailException extends RuntimeException {
        public GuardrailException(String message) { super(message); }
    }

    public static class ResourceNotFoundException extends RuntimeException {
        public ResourceNotFoundException(String message) { super(message); }
    }
}
