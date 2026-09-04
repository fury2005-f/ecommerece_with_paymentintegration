package com.ultimate.ecommerce.cart;

import com.ultimate.ecommerce.domain.Inventory;
import com.ultimate.ecommerce.domain.Product;
import com.ultimate.ecommerce.repo.InventoryRepository;
import com.ultimate.ecommerce.repo.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.*;

/**
 * Redis-first cart (ARCHITECTURE.md §7b). {@code cart:{cartId}} is a hash sku -> qty,
 * TTL 7 days, bumped on every write. Snapshotted into the order at checkout.
 */
@Service
@RequiredArgsConstructor
public class CartService {

    private static final Duration TTL = Duration.ofDays(7);

    private final StringRedisTemplate redis;
    private final ProductRepository productRepository;
    private final InventoryRepository inventoryRepository;

    /** Sellable units right now (available − reserved). A cart line can never exceed this. */
    private int sellable(String sku) {
        return inventoryRepository.findById(sku).map(Inventory::freeToReserve).orElse(0);
    }

    private static String key(String cartId) {
        return "cart:" + cartId;
    }

    public Map<String, Integer> raw(String cartId) {
        Map<Object, Object> entries = redis.opsForHash().entries(key(cartId));
        Map<String, Integer> out = new LinkedHashMap<>();
        entries.forEach((k, v) -> out.put(String.valueOf(k), Integer.valueOf(String.valueOf(v))));
        return out;
    }

    public CartView view(String cartId) {
        Map<String, Integer> raw = raw(cartId);
        List<CartView.Item> items = new ArrayList<>();
        long total = 0;
        for (Map.Entry<String, Integer> e : raw.entrySet()) {
            Product p = productRepository.findById(e.getKey()).orElse(null);
            long unit = p == null ? 0 : p.getPricePaise();
            String name = p == null ? e.getKey() : p.getName();
            long lineTotal = unit * e.getValue();
            total += lineTotal;
            items.add(new CartView.Item(e.getKey(), name, e.getValue(), unit, lineTotal, sellable(e.getKey())));
        }
        return new CartView(cartId, items, total);
    }

    public CartView addItem(String cartId, String sku, int qty) {
        requireProduct(sku);
        if (qty <= 0) qty = 1;
        int avail = sellable(sku);
        if (avail <= 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "out of stock: " + sku);
        int current = raw(cartId).getOrDefault(sku, 0);
        int target = Math.min(current + qty, avail);   // never hold more than exists
        if (target <= 0) {
            redis.opsForHash().delete(key(cartId), sku);
        } else {
            redis.opsForHash().put(key(cartId), sku, Integer.toString(target));
        }
        bump(cartId);
        return view(cartId);
    }

    public CartView setItem(String cartId, String sku, int qty) {
        requireProduct(sku);
        if (qty <= 0) {
            redis.opsForHash().delete(key(cartId), sku);
            bump(cartId);
            return view(cartId);
        }
        int avail = sellable(sku);
        if (avail <= 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "out of stock: " + sku);
        redis.opsForHash().put(key(cartId), sku, Integer.toString(Math.min(qty, avail)));
        bump(cartId);
        return view(cartId);
    }

    public CartView removeItem(String cartId, String sku) {
        redis.opsForHash().delete(key(cartId), sku);
        bump(cartId);
        return view(cartId);
    }

    public void clear(String cartId) {
        redis.delete(key(cartId));
    }

    private void requireProduct(String sku) {
        if (!productRepository.existsById(sku)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "unknown sku: " + sku);
        }
    }

    private void bump(String cartId) {
        redis.expire(key(cartId), TTL);
    }
}
