package com.shine902.entry.dto;

public record LoginResponse(String token, long expiresIn, AdminInfo admin) {
}
