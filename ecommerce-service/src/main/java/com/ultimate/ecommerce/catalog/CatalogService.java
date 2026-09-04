package com.ultimate.ecommerce.catalog;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ultimate.ecommerce.config.AppProperties;
import com.ultimate.ecommerce.domain.Category;
import com.ultimate.ecommerce.domain.Product;
import com.ultimate.ecommerce.repo.CategoryRepository;
import com.ultimate.ecommerce.repo.InventoryRepository;
import com.ultimate.ecommerce.repo.ProductRepository;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class CatalogService {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final InventoryRepository inventoryRepository;
    private final CacheService cache;
    private final AppProperties props;
    private final ObjectMapper objectMapper;

    public record ProductView(String sku, String name, String description, long pricePaise,
                              Long categoryId, String imageUrl, String threeDModelUrl,
                              boolean active, Integer available, Integer reserved, String stockStatus) {}

    public record ProductList(List<ProductView> content, int page, int size, long totalElements, int totalPages) {}

    @SneakyThrows
    public ProductList list(String categorySlug, int page, int size, String q) {
        String queryHash = sha1((categorySlug == null ? "" : categorySlug) + "|" + page + "|" + size + "|" + (q == null ? "" : q));
        String cacheKey = cache.listKey(queryHash);
        String cached = cache.get(cacheKey);
        if (cached != null) {
            return objectMapper.readValue(cached, ProductList.class);
        }
        Long categoryId = null;
        if (categorySlug != null && !categorySlug.isBlank()) {
            categoryId = categoryRepository.findBySlug(categorySlug)
                    .map(Category::getId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown category: " + categorySlug));
        }
        Page<Product> result = productRepository.search(categoryId,
                (q == null || q.isBlank()) ? null : q,
                PageRequest.of(Math.max(page, 0), size <= 0 ? 20 : Math.min(size, 100)));
        List<ProductView> views = result.getContent().stream().map(this::toView).toList();
        ProductList out = new ProductList(views, result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
        cache.put(cacheKey, objectMapper.writeValueAsString(out), props.getCatalog().getCacheTtlSeconds());
        return out;
    }

    @SneakyThrows
    public ProductView get(String sku) {
        String cacheKey = cache.productKey(sku);
        String cached = cache.get(cacheKey);
        if (cached != null) {
            return objectMapper.readValue(cached, ProductView.class);
        }
        Product p = productRepository.findById(sku)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown sku: " + sku));
        ProductView v = toView(p);
        cache.put(cacheKey, objectMapper.writeValueAsString(v), props.getCatalog().getCacheTtlSeconds());
        return v;
    }

    public List<Category> categories() {
        return categoryRepository.findAll();
    }

    /** Call after any product/inventory mutation. */
    public void invalidate(String sku) {
        cache.evictProduct(sku);
        cache.evictAllLists();
    }

    private ProductView toView(Product p) {
        var inv = inventoryRepository.findById(p.getSku()).orElse(null);
        Integer available = inv == null ? null : inv.getAvailable();
        Integer reserved = inv == null ? null : inv.getReserved();
        int sellable = inv == null ? 0 : inv.freeToReserve();
        String status = sellable <= 0 ? "out" : sellable <= 2 ? "low" : "in_stock";
        return new ProductView(p.getSku(), p.getName(), p.getDescription(), p.getPricePaise(),
                p.getCategoryId(), p.getImageUrl(), p.getThreeDModelUrl(), p.isActive(),
                available, reserved, status);
    }

    @SneakyThrows
    private static String sha1(String s) {
        MessageDigest md = MessageDigest.getInstance("SHA-1");
        byte[] d = md.digest(s.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        for (byte b : d) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}
