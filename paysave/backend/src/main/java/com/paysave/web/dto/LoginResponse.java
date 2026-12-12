package com.paysave.web.dto;

public record LoginResponse(String token, String username, long expiresInMs) {
}
