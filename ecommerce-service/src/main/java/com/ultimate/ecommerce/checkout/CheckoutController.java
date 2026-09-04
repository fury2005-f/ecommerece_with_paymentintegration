package com.ultimate.ecommerce.checkout;

import com.ultimate.ecommerce.auth.AuthService;
import com.ultimate.ecommerce.cart.CartController;
import com.ultimate.ecommerce.cart.CartService;
import com.ultimate.ecommerce.checkout.CheckoutDtos.CheckoutRequest;
import com.ultimate.ecommerce.domain.AppUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/checkout")
@RequiredArgsConstructor
@Slf4j
public class CheckoutController {

    private final CheckoutService checkoutService;
    private final CartService cartService;
    private final BankClient bankClient;
    private final AuthService auth;

    @PostMapping
    public ResponseEntity<CheckoutDtos.CheckoutResponse> checkout(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestHeader(value = "X-Force-Failure", required = false) String forceFailureHeader,
            @RequestBody(required = false) CheckoutRequest body,
            HttpServletRequest req,
            HttpServletResponse resp) {

        String cartId = readCartId(req);
        CheckoutRequest effective = body;
        if (forceFailureHeader != null && !forceFailureHeader.isBlank()
                && (body == null || body.forceFailure() == null || body.forceFailure().isBlank())) {
            effective = new CheckoutRequest(
                    body == null ? null : body.items(),
                    body == null ? null : body.customerId(),
                    body == null ? null : body.bankAccountId(),
                    forceFailureHeader);
        }

        AppUser user = auth.currentUser(req).orElse(null);
        CheckoutService.Result result = checkoutService.checkout(idempotencyKey, effective, cartId, user);
        if (result.created() && cartId != null) {
            cartService.clear(cartId);
        }
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(result.body());
    }

    /**
     * Best-effort account confirmation shown on the checkout page. Never blocks an order:
     * an unknown account or an unreachable bank just comes back {@code found=false}.
     */
    @GetMapping("/account-preview")
    public CheckoutDtos.AccountPreview accountPreview(@RequestParam String accountId) {
        if (accountId == null || accountId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "accountId is required");
        }
        return bankClient.preview(accountId.trim());
    }

    private String readCartId(HttpServletRequest req) {
        if (req.getCookies() == null) return null;
        for (var c : req.getCookies()) {
            if (CartController.COOKIE.equals(c.getName())) return c.getValue();
        }
        return null;
    }
}
