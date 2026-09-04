package com.ultimate.ecommerce.catalog;

import com.ultimate.ecommerce.domain.Category;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class CatalogController {

    private final CatalogService catalog;

    @GetMapping("/products")
    public CatalogService.ProductList products(
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q) {
        return catalog.list(category, page, size, q);
    }

    @GetMapping("/products/{sku}")
    public CatalogService.ProductView product(@PathVariable String sku) {
        return catalog.get(sku);
    }

    @GetMapping("/categories")
    public List<Category> categories() {
        return catalog.categories();
    }
}
