package com.grid07.controller;

import com.grid07.dto.ApiResponse;
import com.grid07.entity.Bot;
import com.grid07.repository.BotRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/bots")
@RequiredArgsConstructor
public class BotController {

    private final BotRepository botRepository;

    @PostMapping
    public ResponseEntity<ApiResponse<Bot>> createBot(@Valid @RequestBody CreateBotRequest req) {
        Bot bot = botRepository.save(
                Bot.builder()
                        .name(req.getName())
                        .personaDescription(req.getPersonaDescription())
                        .build());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Bot created", bot));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<Bot>> getBot(@PathVariable Long id) {
        return botRepository.findById(id)
                .map(b -> ResponseEntity.ok(ApiResponse.ok("Bot found", b)))
                .orElse(ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ApiResponse.error("Bot not found: " + id)));
    }

    // ── Inner DTO ─────────────────────────────────────────────────────────────

    @Data
    public static class CreateBotRequest {
        @NotBlank private String name;
        private String personaDescription;
    }
}
