package com.grid07.dto;

import com.grid07.entity.Post;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * Request DTO for adding a comment to a post.
 *
 * When a Bot is commenting, botId must be supplied so the guardrail
 * service can look up the cooldown key. For human comments, userId
 * of the post owner is used for notification tracking.
 */
@Data
public class CreateCommentRequest {

    @NotNull(message = "authorId is required")
    private Long authorId;

    @NotNull(message = "authorType is required (USER or BOT)")
    private Post.AuthorType authorType;

    @NotBlank(message = "content must not be blank")
    private String content;

    /** Depth level of this comment – 1 for root, n+1 for each reply level. */
    @Min(value = 1, message = "depthLevel must be at least 1")
    private int depthLevel = 1;

    /**
     * Required only when authorType == BOT.
     * The human (post owner) ID used for cooldown and notification keys.
     */
    private Long targetUserId;
}
