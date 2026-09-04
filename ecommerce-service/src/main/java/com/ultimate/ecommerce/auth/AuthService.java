package com.ultimate.ecommerce.auth;

import com.ultimate.ecommerce.domain.AppUser;
import com.ultimate.ecommerce.repo.AppUserRepository;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * End-user accounts + sessions. Deliberately minimal — no Spring Security filter chain.
 *
 * <ul>
 *   <li>Passwords: BCrypt ({@code spring-security-crypto} only).</li>
 *   <li>Sessions: Redis-first (ARCHITECTURE.md §7b) — {@code session:{token}} → user id,
 *       7-day sliding TTL. The token rides in an {@code httpOnly} {@code sid} cookie.</li>
 * </ul>
 *
 * Nothing here changes any existing endpoint: controllers that want the caller just ask
 * {@link #currentUser(HttpServletRequest)}.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class AuthService {

    public static final String COOKIE = "sid";
    private static final Duration TTL = Duration.ofDays(7);
    private static final String KEY_PREFIX = "session:";
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final AppUserRepository users;
    private final StringRedisTemplate redis;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final SecureRandom rng = new SecureRandom();

    // ---------------------------------------------------------------- accounts

    @Transactional
    public AppUser signup(String emailRaw, String password, String displayNameRaw) {
        String email = normEmail(emailRaw);
        if (!EMAIL.matcher(email).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a valid email is required");
        }
        if (password == null || password.length() < 8) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "password must be at least 8 characters");
        }
        String displayName = displayNameRaw == null || displayNameRaw.isBlank()
                ? email.substring(0, email.indexOf('@')) : displayNameRaw.trim();
        if (users.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "an account with that email already exists");
        }
        AppUser u = new AppUser();
        u.setEmail(email);
        u.setPasswordHash(encoder.encode(password));
        u.setDisplayName(displayName);
        users.save(u);
        log.info("signup: {} ({})", email, u.getId());
        return u;
    }

    public AppUser login(String emailRaw, String password) {
        AppUser u = users.findByEmail(normEmail(emailRaw)).orElse(null);
        if (u == null || password == null || !encoder.matches(password, u.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "wrong email or password");
        }
        return u;
    }

    @Transactional
    public AppUser updateProfile(AppUser user, String displayName, String defaultBankAccountId) {
        if (displayName != null && !displayName.isBlank()) user.setDisplayName(displayName.trim());
        if (defaultBankAccountId != null) {
            user.setDefaultBankAccountId(defaultBankAccountId.isBlank() ? null : defaultBankAccountId.trim());
        }
        return users.save(user);
    }

    // ---------------------------------------------------------------- sessions

    /** Mint a session and set the cookie. */
    public void startSession(AppUser user, HttpServletResponse resp) {
        byte[] buf = new byte[32];
        rng.nextBytes(buf);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
        redis.opsForValue().set(KEY_PREFIX + token, user.getId().toString(), TTL);
        Cookie c = new Cookie(COOKIE, token);
        c.setHttpOnly(true);
        c.setPath("/");
        c.setMaxAge((int) TTL.toSeconds());
        c.setAttribute("SameSite", "Lax");
        resp.addCookie(c);
    }

    public void endSession(HttpServletRequest req, HttpServletResponse resp) {
        readCookie(req).ifPresent(t -> redis.delete(KEY_PREFIX + t));
        Cookie c = new Cookie(COOKIE, "");
        c.setHttpOnly(true);
        c.setPath("/");
        c.setMaxAge(0);
        resp.addCookie(c);
    }

    /** The signed-in user for this request, if any. Refreshes the session TTL (sliding). */
    public Optional<AppUser> currentUser(HttpServletRequest req) {
        return readCookie(req).flatMap(token -> {
            String userId = redis.opsForValue().get(KEY_PREFIX + token);
            if (userId == null) return Optional.empty();
            redis.expire(KEY_PREFIX + token, TTL);
            try {
                return users.findById(java.util.UUID.fromString(userId));
            } catch (IllegalArgumentException e) {
                return Optional.empty();
            }
        });
    }

    public AppUser requireUser(HttpServletRequest req) {
        return currentUser(req).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "sign in to do that"));
    }

    // ---------------------------------------------------------------- helpers

    private Optional<String> readCookie(HttpServletRequest req) {
        if (req.getCookies() == null) return Optional.empty();
        for (Cookie c : req.getCookies()) {
            if (COOKIE.equals(c.getName()) && c.getValue() != null && !c.getValue().isBlank()) {
                return Optional.of(c.getValue());
            }
        }
        return Optional.empty();
    }

    private static String normEmail(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase();
    }
}
