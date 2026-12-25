package com.defenders.org.api.security;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Emite y valida tokens de sesion firmados con HMAC-SHA256. */
@Service
public class AuthTokenService {
    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    private final byte[] secret;
    private final long ttlSeconds;
    private final ObjectMapper mapper;

    public AuthTokenService(
            @Value("${actel.token.secret}") String secret,
            @Value("${actel.token.ttl-seconds}") long ttlSeconds,
            ObjectMapper mapper) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.ttlSeconds = ttlSeconds;
        this.mapper = mapper;
    }

    public String createToken(String userId, String role, String mentorId) {
        long now = Instant.now().getEpochSecond();
        try {
            String payload = mapper.writeValueAsString(Map.of(
                    "sub", userId,
                    "role", role,
                    "mentorId", mentorId == null ? "" : mentorId,
                    "iat", now,
                    "exp", now + ttlSeconds));
            String encodedPayload = ENCODER.encodeToString(payload.getBytes(StandardCharsets.UTF_8));
            String signature = sign(encodedPayload);
            return encodedPayload + "." + signature;
        } catch (Exception error) {
            throw new IllegalStateException("No se pudo generar el token de sesión.", error);
        }
    }

    public TokenClaims verify(String token) {
        if (token == null || token.isBlank()) {
            throw unauthorized();
        }
        String[] parts = token.split("\\.", -1);
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            throw unauthorized();
        }
        String expected = sign(parts[0]);
        if (!MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                parts[1].getBytes(StandardCharsets.UTF_8))) {
            throw unauthorized();
        }
        try {
            String payload = new String(DECODER.decode(parts[0]), StandardCharsets.UTF_8);
            JsonNode json = mapper.readTree(payload);
            long exp = json.path("exp").asLong(0);
            if (exp <= Instant.now().getEpochSecond()) {
                throw unauthorized();
            }
            String userId = json.path("sub").asText("");
            String role = json.path("role").asText("");
            String mentorId = json.path("mentorId").asText("");
            if (userId.isBlank() || role.isBlank()) {
                throw unauthorized();
            }
            return new TokenClaims(userId, role, mentorId, exp);
        } catch (ResponseStatusException error) {
            throw error;
        } catch (Exception error) {
            throw unauthorized();
        }
    }

    private String sign(String data) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secret, HMAC_ALGORITHM));
            return ENCODER.encodeToString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception error) {
            throw new IllegalStateException("No se pudo firmar el token de sesión.", error);
        }
    }

    private ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token de sesión no válido o caducado.");
    }

    public record TokenClaims(String userId, String role, String mentorId, long expiresAt) {
    }
}
