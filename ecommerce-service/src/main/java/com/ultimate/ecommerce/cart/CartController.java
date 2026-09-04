package com.ultimate.ecommerce.cart;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/cart")
@RequiredArgsConstructor
public class CartController {

    public static final String COOKIE = "cartId";

    private final CartService cartService;

    public record AddItem(String sku, Integer qty) {}
    public record SetQty(Integer qty) {}

    @GetMapping
    public CartView get(HttpServletRequest req, HttpServletResponse resp) {
        return cartService.view(cartId(req, resp));
    }

    @PostMapping("/items")
    public CartView add(@RequestBody AddItem body, HttpServletRequest req, HttpServletResponse resp) {
        return cartService.addItem(cartId(req, resp), body.sku(), body.qty() == null ? 1 : body.qty());
    }

    @PutMapping("/items/{sku}")
    public CartView set(@PathVariable String sku, @RequestBody SetQty body,
                        HttpServletRequest req, HttpServletResponse resp) {
        return cartService.setItem(cartId(req, resp), sku, body.qty() == null ? 0 : body.qty());
    }

    @DeleteMapping("/items/{sku}")
    public CartView remove(@PathVariable String sku, HttpServletRequest req, HttpServletResponse resp) {
        return cartService.removeItem(cartId(req, resp), sku);
    }

    @DeleteMapping
    public CartView clear(HttpServletRequest req, HttpServletResponse resp) {
        String id = cartId(req, resp);
        cartService.clear(id);
        return cartService.view(id);
    }

    /** Read the cartId cookie, minting + setting one (httpOnly) if absent. */
    static String cartId(HttpServletRequest req, HttpServletResponse resp) {
        if (req.getCookies() != null) {
            for (Cookie c : req.getCookies()) {
                if (COOKIE.equals(c.getName()) && c.getValue() != null && !c.getValue().isBlank()) {
                    return c.getValue();
                }
            }
        }
        String id = "cart_" + UUID.randomUUID().toString().replace("-", "");
        Cookie c = new Cookie(COOKIE, id);
        c.setHttpOnly(true);
        c.setPath("/");
        c.setMaxAge((int) java.time.Duration.ofDays(7).getSeconds());
        resp.addCookie(c);
        return id;
    }
}
