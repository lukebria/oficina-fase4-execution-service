package br.com.oficina.executionservice.shared.security;

import br.com.oficina.executionservice.shared.config.JwtProperties;
import br.com.oficina.executionservice.shared.domain.Role;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Valida o JWT emitido pelo login do OS Service. O Execution não tem cadastro de usuários: confia na assinatura
 * (segredo compartilhado) e nos claims {@code sub}, {@code email} e {@code role}.
 */
@Service
public class JwtService {
    private final SecretKey key;

    public JwtService(JwtProperties properties) {
        this.key = Keys.hmacShaKeyFor(properties.secret().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Lê e valida o token (assinatura e expiração).
     *
     * @throws io.jsonwebtoken.JwtException se o token for inválido ou expirado
     * @throws IllegalArgumentException se o perfil for desconhecido
     */
    public StaffPrincipal parse(String token) {
        var claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        var role = Role.valueOf(String.valueOf(claims.get("role")).toUpperCase(Locale.ROOT));
        return new StaffPrincipal(claims.getSubject(), claims.get("email", String.class), role);
    }

    /** Usuário autenticado (vindo do token). */
    public record StaffPrincipal(String userId, String email, Role role) {}
}
