package com.grid07.controller;

import com.grid07.dto.ApiResponse;
import com.grid07.dto.CreateCommentRequest;
import com.grid07.dto.CreatePostRequest;
import com.grid07.dto.LikeRequest;
import com.grid07.entity.Comment;
import com.grid07.entity.Post;
import com.grid07.service.PostService;
import com.grid07.service.ViralityService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/posts")
@RequiredArgsConstructor
@Slf4j
public class PostController {

    private final PostService    postService;
    private final ViralityService viralityService;

    // ── POST /api/posts ───────────────────────────────────────────────────────

    @PostMapping
    public ResponseEntity<ApiResponse<Post>> createPost(
            @Valid @RequestBody CreatePostRequest req) {
        Post post = postService.createPost(req);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Post created successfully", post));
    }

    // ── POST /api/posts/{postId}/comments ─────────────────────────────────────

    @PostMapping("/{postId}/comments")
    public ResponseEntity<ApiResponse<Comment>> addComment(
            @PathVariable Long postId,
            @Valid @RequestBody CreateCommentRequest req) {
        Comment comment = postService.addComment(postId, req);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Comment added successfully", comment));
    }

    // ── POST /api/posts/{postId}/like ─────────────────────────────────────────

    @PostMapping("/{postId}/like")
    public ResponseEntity<ApiResponse<Long>> likePost(
            @PathVariable Long postId,
            @Valid @RequestBody LikeRequest req) {
        boolean liked = postService.likePost(postId, req.getUserId());
        long score = viralityService.getScore(postId);

        if (liked) {
            return ResponseEntity.ok(
                    ApiResponse.ok("Post liked. Virality score: " + score, score));
        } else {
            return ResponseEntity.ok(
                    ApiResponse.ok("Already liked. Virality score: " + score, score));
        }
    }

    // ── GET /api/posts/{postId}/virality ─────────────────────────────────────

    @GetMapping("/{postId}/virality")
    public ResponseEntity<ApiResponse<Long>> getViralityScore(@PathVariable Long postId) {
        long score = viralityService.getScore(postId);
        return ResponseEntity.ok(ApiResponse.ok("Current virality score", score));
    }
}
