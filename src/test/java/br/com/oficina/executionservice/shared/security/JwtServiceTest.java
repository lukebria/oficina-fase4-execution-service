package br.com.oficina.executionservice.shared.security;

import br.com.oficina.executionservice.shared.config.JwtProperties;
import br.com.oficina.executionservice.shared.domain.Role;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.security.SignatureException;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {
    private final JwtService jwtService = new JwtService(new JwtProperties(TestTokens.SECRET));

    @Test
    void shouldReadPrincipalFromOsServiceToken() {
        var principal = jwtService.parse(TestTokens.forRole("MECHANIC"));

        assertThat(principal.userId()).isEqualTo("7");
        assertThat(principal.email()).isEqualTo("mechanic@oficina.com");
        assertThat(principal.role()).isEqualTo(Role.MECHANIC);
    }

    @Test
    void shouldRejectTokenSignedWithAnotherSecret() {
        var foreign = TestTokens.forRole("ADMIN", "outro-segredo-outro-segredo-outro-segredo-123", Instant.now().plusSeconds(60));

        assertThatThrownBy(() -> jwtService.parse(foreign)).isInstanceOf(SignatureException.class);
    }

    @Test
    void shouldRejectExpiredToken() {
        var expired = TestTokens.forRole("ADMIN", TestTokens.SECRET, Instant.now().minusSeconds(5));

        assertThatThrownBy(() -> jwtService.parse(expired)).isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void shouldRejectUnknownRole() {
        var token = TestTokens.forRole("CUSTOMER");

        assertThatThrownBy(() -> jwtService.parse(token)).isInstanceOf(IllegalArgumentException.class);
    }
}
