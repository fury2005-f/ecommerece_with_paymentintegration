package com.ultimate.ecommerce.dev;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/dev")
@RequiredArgsConstructor
public class DevController {

    private final SeedService seedService;
    private final StringRedisTemplate redis;

    @PostMapping("/seed")
    public SeedService.SeedResult seed() {
        return seedService.seed();
    }

    /** Dev-only: inspect a token bucket's remaining tokens. */
    @GetMapping("/rl-status")
    public Map<String, Object> rlStatus(@RequestParam String key) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("key", key);
        Object tokens = redis.opsForHash().get(key, "tokens");
        Object lastRefill = redis.opsForHash().get(key, "lastRefill");
        out.put("tokens", tokens);
        out.put("lastRefill", lastRefill);
        out.put("ttlMs", redis.getExpire(key, java.util.concurrent.TimeUnit.MILLISECONDS));
        return out;
    }
}
