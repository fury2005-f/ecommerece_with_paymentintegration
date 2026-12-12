package com.paysave.web;

import com.paysave.config.AuthProperties;
import com.paysave.security.JwtService;
import com.paysave.web.dto.LoginRequest;
import com.paysave.web.dto.LoginResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Single merchant-admin login. Deliberately simple for a demo: one configured
 * username/password (see AuthProperties / README), a signed JWT for everything after.
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthProperties authProperties;
    private final JwtService jwtService;

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        if (!authProperties.getAdminUsername().equals(request.username())
                || !authProperties.getAdminPassword().equals(request.password())) {
            return ResponseEntity.status(401).build();
        }
        String token = jwtService.generateToken(request.username());
        return ResponseEntity.ok(new LoginResponse(token, request.username(), authProperties.getJwtExpirationMs()));
    }
}
