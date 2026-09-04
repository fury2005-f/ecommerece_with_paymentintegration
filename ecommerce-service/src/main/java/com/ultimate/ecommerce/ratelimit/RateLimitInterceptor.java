package com.ultimate.ecommerce.ratelimit;

import com.ultimate.ecommerce.config.AppProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.List;

/**
 * Token-bucket rate limiter (ARCHITECTURE.md §7c). Atomic via a Lua script in Redis.
 * Applies to {@code /api/checkout} + {@code /api/payments/**} (per customer/ip) and, more
 * loosely, to the heavy read endpoints (per ip).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class RateLimitInterceptor implements HandlerInterceptor {

    private final StringRedisTemplate redis;
    @SuppressWarnings("rawtypes")
    private final RedisScript tokenBucketScript;
    private final AppProperties props;

    @Override
    @SuppressWarnings("unchecked")
    public boolean preHandle(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                             @NonNull Object handler) {
        String path = request.getRequestURI();
        String bucketKey;
        AppProperties.RateLimit.Bucket cfg;

        if (path.startsWith("/api/checkout") || path.startsWith("/api/payments")) {
            String customer = request.getHeader("X-Customer-Id");
            String id = (customer != null && !customer.isBlank()) ? customer : clientIp(request);
            bucketKey = "rl:checkout:" + id;
            cfg = props.getRatelimit().getCheckout();
        } else {
            bucketKey = "rl:read:" + clientIp(request);
            cfg = props.getRatelimit().getRead();
        }

        try {
            List<Long> res = (List<Long>) redis.execute(tokenBucketScript, List.of(bucketKey),
                    Long.toString(cfg.getCapacity()),
                    Long.toString(cfg.getRefillTokens()),
                    Long.toString(cfg.getRefillPeriodMs()),
                    Long.toString(System.currentTimeMillis()),
                    "1");
            if (res == null || res.isEmpty()) return true; // fail-open if Redis misbehaves

            long allowed = res.get(0);
            long remaining = res.size() > 1 ? res.get(1) : 0;
            long retryAfterMs = res.size() > 2 ? res.get(2) : 0;
            response.setHeader("X-RateLimit-Remaining", Long.toString(remaining));

            if (allowed == 1L) return true;

            long retryAfterSec = Math.max(1, (long) Math.ceil(retryAfterMs / 1000.0));
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setHeader("Retry-After", Long.toString(retryAfterSec));
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"rate_limited\",\"retryAfterSeconds\":" + retryAfterSec + "}");
            log.warn("rate limit exceeded key={} path={} retryAfterSec={}", bucketKey, path, retryAfterSec);
            return false;
        } catch (Exception e) {
            log.warn("rate limiter error ({}) — failing open", e.toString());
            return true;
        }
    }

    private static String clientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) return xff.split(",")[0].trim();
        return request.getRemoteAddr();
    }
}
