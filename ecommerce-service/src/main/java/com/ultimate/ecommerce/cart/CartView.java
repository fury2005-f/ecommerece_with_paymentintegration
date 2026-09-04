package com.ultimate.ecommerce.cart;

import java.util.List;

public record CartView(String cartId, List<Item> items, long totalPaise) {
    public record Item(String sku, String name, int qty, long unitPaise, long lineTotalPaise, int available) {}
}
