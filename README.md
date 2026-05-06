# Grid07 – Backend Engineering Assignment

Spring Boot microservice acting as a central API gateway and guardrail system for AI-driven content interactions.

---

## Tech Stack

| Layer       | Technology                            |
|-------------|---------------------------------------|
| Language    | Java 17                               |
| Framework   | Spring Boot 3.2.x                     |
| Database    | PostgreSQL 16 (via Spring Data JPA)   |
| Cache/Locks | Redis 7 (via Spring Data Redis)       |
| Build       | Maven                                 |

---

## Quick Start

```bash
# 1. Spin up Postgres + Redis
docker-compose up -d

# 2. Build and run the application
./mvnw spring-boot:run
```

The API is available at `http://localhost:8080`.

---

## Project Structure

```
src/main/java/com/grid07/
├── Grid07Application.java          # Entry point + @EnableScheduling
├── config/
│   ├── RedisConfig.java            # RedisTemplate beans
│   └── RedisKeys.java              # Centralised key templates
├── controller/
│   ├── PostController.java
│   ├── UserController.java
│   ├── BotController.java
│   └── GlobalExceptionHandler.java
├── dto/                            # Request/Response DTOs
├── entity/                         # JPA entities (User, Bot, Post, Comment, Like)
├── repository/                     # Spring Data JPA repositories
└── service/
    ├── PostService.java            # Orchestrator – DB writes after Redis gate
    ├── GuardrailService.java       # Atomic Redis locks (Phase 2)
    ├── ViralityService.java        # Real-time virality score (Phase 2)
    ├── NotificationService.java    # Smart batching (Phase 3)
    └── NotificationSweeper.java    # @Scheduled CRON sweeper (Phase 3)
```

---

## REST Endpoints

| Method | Endpoint                          | Description                     |
|--------|-----------------------------------|---------------------------------|
| POST   | `/api/users`                      | Create a user                   |
| POST   | `/api/bots`                       | Create a bot                    |
| POST   | `/api/posts`                      | Create a post                   |
| POST   | `/api/posts/{id}/comments`        | Add a comment (with guardrails) |
| POST   | `/api/posts/{id}/like`            | Like a post (+20 virality)      |
| GET    | `/api/posts/{id}/virality`        | Get current virality score      |

---

## Phase 2: Thread Safety – How Atomic Locks Work

### Problem
Under 200 concurrent requests, a naive check-then-act pattern suffers from a TOCTOU (Time-Of-Check-Time-Of-Use) race condition. Two threads could both read `bot_count = 99`, both decide "allowed", and both write → resulting in 101 comments.

### Solution: Redis INCR as an Atomic Compare-and-Reserve

Redis `INCR` is a single, atomic server-side command guaranteed to return unique sequential values regardless of concurrent callers.

```
Thread A          Thread B          Redis bot_count
   │                 │                    99
   ├── INCR ─────────┤──────────────→    100  (A gets 100 → ALLOW)
   │                 ├── INCR ──────→    101  (B gets 101 → DENY + DECR)
   │                 │                    ↓
   │                 │               DECR → 100 (slot returned)
```

The key insight: **no two threads can ever receive the same post-INCR value**. The slot is "given back" via DECR only when the cap is exceeded, so exactly 100 comments are ever allowed.

```java
Long count = redisTemplate.opsForValue().increment(key); // atomic INCR
if (count > horizontalCap) {
    redisTemplate.opsForValue().decrement(key);          // return the slot
    throw new GuardrailException("...429...");
}
// proceed – slot is ours
```

### Cooldown Locks

Cooldown keys use `SET NX` (set if not exists), which is also atomic. Only one thread can ever win the creation race – guaranteeing the cooldown window is opened exactly once.

### Depth Cap

A pure arithmetic check (`depthLevel > 20`) – no Redis operation needed.

### Data Integrity

The `PostService` is structured so that **all Redis guardrail checks run before any JPA/SQL transaction is opened**. If Redis rejects the action, no database write ever happens.

---

## Phase 3: Notification Engine

- **Immediate send** – first bot interaction in a 15-minute window: logs `Push Notification Sent to User {id}` and stamps a 15-minute TTL cooldown key.
- **Batching** – subsequent interactions within the window: pushes a string to `user:{id}:pending_notifs` (Redis List).
- **CRON Sweeper** – runs every 5 minutes, pops all pending messages, logs a summarised notification, and clears the list.

---

## Redis Keys Reference

| Key Pattern                        | Type    | TTL        | Purpose                         |
|------------------------------------|---------|------------|---------------------------------|
| `post:{id}:virality_score`         | String  | None       | Running virality score          |
| `post:{id}:bot_count`              | String  | None       | Atomic bot reply counter        |
| `cooldown:bot_{id}:human_{id}`     | String  | 10 minutes | Bot-human interaction cooldown  |
| `user:{id}:pending_notifs`         | List    | None       | Queued notification messages    |
| `notif_cooldown:user_{id}`         | String  | 15 minutes | Notification send cooldown      |

---

## Postman Collection

Import `Grid07_Postman_Collection.json` into Postman. Set the `baseUrl`, `userId`, `botId`, and `postId` collection variables to match your local data.
