package com.ultimate.ecommerce.auth;

import com.ultimate.ecommerce.domain.AppUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService auth;

    public record SignupRequest(String email, String password, String displayName) {}
    public record LoginRequest(String email, String password) {}
    public record ProfileUpdate(String displayName, String defaultBankAccountId) {}
    public record MeView(String id, String email, String displayName, String defaultBankAccountId) {
        static MeView of(AppUser u) {
            return new MeView(u.getId().toString(), u.getEmail(), u.getDisplayName(), u.getDefaultBankAccountId());
        }
    }

    @PostMapping("/signup")
    public MeView signup(@RequestBody SignupRequest body, HttpServletResponse resp) {
        AppUser u = auth.signup(body.email(), body.password(), body.displayName());
        auth.startSession(u, resp);
        return MeView.of(u);
    }

    @PostMapping("/login")
    public MeView login(@RequestBody LoginRequest body, HttpServletResponse resp) {
        AppUser u = auth.login(body.email(), body.password());
        auth.startSession(u, resp);
        return MeView.of(u);
    }

    @PostMapping("/logout")
    public void logout(HttpServletRequest req, HttpServletResponse resp) {
        auth.endSession(req, resp);
    }

    @GetMapping("/me")
    public MeView me(HttpServletRequest req) {
        return MeView.of(auth.requireUser(req));
    }

    @PutMapping("/me")
    public MeView update(@RequestBody ProfileUpdate body, HttpServletRequest req) {
        AppUser u = auth.requireUser(req);
        return MeView.of(auth.updateProfile(u, body.displayName(), body.defaultBankAccountId()));
    }
}
