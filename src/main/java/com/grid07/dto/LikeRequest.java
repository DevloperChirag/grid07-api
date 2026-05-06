package com.grid07.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * Request DTO for liking a post.
 * Only human users can like posts (adds +20 to virality score).
 */
@Data
public class LikeRequest {
    @NotNull(message = "userId is required")
    private Long userId;
}
