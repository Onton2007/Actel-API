package com.defenders.org.api.service;

import com.defenders.org.api.domain.OnboardingModels.Principal;
import com.defenders.org.api.domain.OnboardingModels.ViewConfig;
import com.defenders.org.api.domain.OnboardingModels.WarningRequest;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OnboardingServiceTests {
    private static final Principal ADMIN = new Principal("admin-1", "admin", "", "Marta");
    private static final Principal MENTOR = new Principal("mentor-1", "mentor", "mentor-1", "Laura");

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final OnboardingService service = new OnboardingService(jdbc);

    @Test
    void updatesOnlyKnownTaskStatusesAndAdminRole() {
        assertThrows(ResponseStatusException.class,
                () -> service.updateTaskStatus(MENTOR, "task-4", "verified"));
        assertThrows(ResponseStatusException.class,
                () -> service.updateTaskStatus(ADMIN, "task-4", "unknown"));
        assertEquals(4, service.getStatuses().size());
    }

    @Test
    void createsAndDeletesWarningsForKnownEmployees() {
        when(jdbc.query(anyString(), any(org.springframework.jdbc.core.RowMapper.class), any(Object[].class)))
                .thenReturn(java.util.List.of("60000000-0000-0000-0000-000000000004"));
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        String employeeId = "60000000-0000-0000-0000-000000000004";
        var created = service.createWarning(
                MENTOR,
                new WarningRequest(employeeId, "Reunión", "Revisar agenda", "info"));
        assertEquals("Reunión", created.title());
        assertEquals(employeeId, created.employeeId());

        assertThrows(ResponseStatusException.class,
                () -> service.createWarning(
                        ADMIN,
                        new WarningRequest(employeeId, "Reunión", "Revisar agenda", "info")));
    }

    @Test
    void rejectsWarningsForUnknownEmployees() {
        when(jdbc.query(anyString(), any(org.springframework.jdbc.core.RowMapper.class), any(Object[].class)))
                .thenReturn(java.util.List.of());
        assertThrows(ResponseStatusException.class,
                () -> service.createWarning(
                        MENTOR,
                        new WarningRequest("missing", "Título", "Mensaje", "info")));
    }

    @Test
    void rejectsWarningsExceedingInputLimits() {
        assertThrows(ResponseStatusException.class,
                () -> service.createWarning(
                        MENTOR,
                        new WarningRequest("00000000-0000-0000-0000-000000000001",
                                "T".repeat(101), "Mensaje", "info")));
    }

    @Test
    void validatesViewConfiguration() {
        assertThrows(ResponseStatusException.class,
                () -> service.updateViewConfig(
                        new ViewConfig("Hola", "purple", true)));
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        assertEquals("Hola", service.updateViewConfig(new ViewConfig("Hola", "green", false)).welcomeText());
    }
}
