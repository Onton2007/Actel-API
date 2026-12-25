package com.defenders.org.api.security;

import com.defenders.org.api.domain.OnboardingModels.LoginRequest;
import com.defenders.org.api.domain.OnboardingModels.LoginResponse;
import com.defenders.org.api.domain.OnboardingModels.Principal;
import java.sql.ResultSet;
import java.sql.SQLException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Autenticacion contra users (bcrypt) y resolucion del principal desde el token. */
@Service
public class AuthService {
    private final JdbcTemplate jdbc;
    private final AuthTokenService tokens;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    public AuthService(JdbcTemplate jdbc, AuthTokenService tokens) {
        this.jdbc = jdbc;
        this.tokens = tokens;
    }

    public LoginResponse login(LoginRequest request) {
        if (request == null
                || request.dni() == null
                || request.password() == null
                || request.dni().isBlank()
                || request.password().isBlank()) {
            throw badCredentials();
        }
        String dni = request.dni().strip().toUpperCase();
        UserRow user = jdbc.query(
                """
                SELECT id::text, first_name, last_name, password_hash, app_role::text
                FROM users
                WHERE upper(national_id) = ? AND is_active = true
                """,
                (rs, rowNum) -> readUser(rs),
                dni).stream().findFirst().orElseThrow(AuthService::badCredentials);

        if (!passwordEncoder.matches(request.password(), user.passwordHash())) {
            throw badCredentials();
        }
        String role = toFrontendRole(user.appRole());
        String mentorId = "mentor".equals(role) ? user.id() : "";
        String token = tokens.createToken(user.id(), role, mentorId);
        jdbc.update("UPDATE users SET last_login_at = now() WHERE id = CAST(? AS uuid)", user.id());
        return new LoginResponse(role, user.id(), token, mentorId);
    }

    public Principal authenticate(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.regionMatches(true, 0, "Bearer ", 0, 7)) {
            throw unauthorized();
        }
        AuthTokenService.TokenClaims claims = tokens.verify(authorizationHeader.substring(7).strip());
        UserRow user = jdbc.query(
                """
                SELECT id::text, first_name, last_name, password_hash, app_role::text
                FROM users
                WHERE id = CAST(? AS uuid) AND is_active = true
                """,
                (rs, rowNum) -> readUser(rs),
                claims.userId()).stream().findFirst().orElseThrow(AuthService::unauthorized);

        String role = toFrontendRole(user.appRole());
        if (!role.equals(claims.role())) {
            throw unauthorized();
        }
        String mentorId = "mentor".equals(role) ? user.id() : "";
        return new Principal(user.id(), role, mentorId, user.name());
    }

    public static String toFrontendRole(String appRole) {
        return switch (appRole == null ? "" : appRole) {
            case "admin_hr" -> "admin";
            case "manager" -> "mentor";
            case "employee" -> "employee";
            default -> throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Rol de usuario no reconocido.");
        };
    }

    private static UserRow readUser(ResultSet rs) throws SQLException {
        return new UserRow(
                rs.getString("id"),
                rs.getString("first_name") + " " + rs.getString("last_name"),
                rs.getString("password_hash"),
                rs.getString("app_role"));
    }

    private static ResponseStatusException badCredentials() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "DNI o contraseña incorrectos.");
    }

    private static ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Se requiere una sesión válida.");
    }

    private record UserRow(String id, String name, String passwordHash, String appRole) {
    }
}
