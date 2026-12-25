package com.defenders.org.api.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class AuthTokenServiceTests {
    private final AuthTokenService tokens =
            new AuthTokenService("test-secret-value", 3600, new ObjectMapper());

    @Test
    void signsAndVerifiesTokenClaims() {
        String token = tokens.createToken("60000000-0000-0000-0000-000000000002", "mentor",
                "60000000-0000-0000-0000-000000000002");
        var claims = tokens.verify(token);

        assertEquals("60000000-0000-0000-0000-000000000002", claims.userId());
        assertEquals("mentor", claims.role());
        assertEquals("60000000-0000-0000-0000-000000000002", claims.mentorId());
    }

    @Test
    void rejectsTamperedAndMalformedTokens() {
        String token = tokens.createToken("user-1", "admin", "");
        assertThrows(ResponseStatusException.class, () -> tokens.verify(token + "x"));
        assertThrows(ResponseStatusException.class, () -> tokens.verify("not-a-token"));
        assertThrows(ResponseStatusException.class, () -> tokens.verify(""));
    }

    @Test
    void rejectsExpiredTokens() {
        AuthTokenService expiredService = new AuthTokenService("test-secret-value", -10, new ObjectMapper());
        String token = expiredService.createToken("user-1", "admin", "");
        assertThrows(ResponseStatusException.class, () -> tokens.verify(token));
    }
}
