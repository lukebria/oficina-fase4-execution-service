package br.com.oficina.executionservice.shared.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

/** Gera tokens no mesmo formato do login do OS Service (sub = id do usuário, claims role e email). */
public final class TestTokens {
    public static final String SECRET = "teste-teste-teste-teste-teste-teste-teste-teste";

    private TestTokens() {
    }

    public static String forRole(String role) {
        return forRole(role, SECRET, Instant.now().plusSeconds(3600));
    }

    public static String forRole(String role, String secret, Instant expiresAt) {
        return Jwts.builder()
                .subject("7")
                .claim("role", role)
                .claim("email", role.toLowerCase() + "@oficina.com")
                .issuedAt(Date.from(Instant.now().minusSeconds(60)))
                .expiration(Date.from(expiresAt))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }

    public static String bearer(String role) {
        return "Bearer " + forRole(role);
    }
}
