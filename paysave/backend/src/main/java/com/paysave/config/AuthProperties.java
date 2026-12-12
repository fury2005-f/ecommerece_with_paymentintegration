package com.paysave.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Auth config for the single merchant-admin login. This is a hackathon demo, not a
 * multi-tenant SaaS: one admin account, plain-text credential comparison (never do
 * this in production), a signed JWT for everything after login.
 */
@Component
@ConfigurationProperties(prefix = "paysave.auth")
@Data
public class AuthProperties {
    private String adminUsername = "admin";
    private String adminPassword = "admin123";
    /** HMAC secret for signing JWTs. Must be >= 32 bytes for HS256. Override via env var in any real deployment. */
    private String jwtSecret = "paysave-demo-jwt-secret-change-me-please-32bytes-min";
    private long jwtExpirationMs = 86_400_000L; // 24h
}
