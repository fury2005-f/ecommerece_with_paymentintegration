package com.ultimate.ecommerce.catalog;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Set;

/**
 * Cache-aside helper for the catalog (Redis). Keys:
 *  - {@code cat:product:{sku}}      JSON product view
 *  - {@code cat:list:{sha1(query)}} JSON product page
 *  - {@code stock:{sku}}            integer sellable-stock mirror (available - reserved)
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CacheService {

    private final StringRedisTemplate redis;

    public String productKey(String sku) {
        return "cat:product:" + sku;
    }

    public String listKey(String queryHash) {
        return "cat:list:" + queryHash;
    }

    public String get(String key) {
        try {
            return redis.opsForValue().get(key);
        } catch (RuntimeException e) {
            log.warn("redis get {} failed: {}", key, e.toString());
            return null;
        }
    }

    public void put(String key, String json, long ttlSeconds) {
        try {
            redis.opsForValue().set(key, json, Duration.ofSeconds(ttlSeconds));
        } catch (RuntimeException e) {
            log.warn("redis put {} failed: {}", key, e.toString());
        }
    }

    public void evictProduct(String sku) {
        try {
            redis.delete(redis.keys("cat:list:*"));
            redis.delete(productKey(sku));
        } catch (RuntimeException e) {
            log.warn("redis evictProduct {} failed: {}", sku, e.toString());
        }
    }

    public void evictAllLists() {
        try {
            Set<String> keys = redis.keys("cat:list:*");
            if (keys != null && !keys.isEmpty()) redis.delete(keys);
        } catch (RuntimeException e) {
            log.warn("redis evictAllLists failed: {}", e.toString());
        }
    }

    public void setStock(String sku, int sellable) {
        try {
            redis.opsForValue().set("stock:" + sku, Integer.toString(Math.max(sellable, 0)));
        } catch (RuntimeException e) {
            log.warn("redis setStock {} failed: {}", sku, e.toString());
        }
    }

    public Integer getStock(String sku) {
        try {
            String v = redis.opsForValue().get("stock:" + sku);
            return v == null ? null : Integer.valueOf(v);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
