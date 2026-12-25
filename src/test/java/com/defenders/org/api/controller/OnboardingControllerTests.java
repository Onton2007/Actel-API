package com.defenders.org.api.controller;

import com.defenders.org.api.domain.OnboardingModels.LoginRequest;
import com.defenders.org.api.domain.OnboardingModels.LoginResponse;
import com.defenders.org.api.domain.OnboardingModels.Principal;
import com.defenders.org.api.domain.OnboardingModels.StatusOption;
import com.defenders.org.api.domain.OnboardingModels.Warning;
import com.defenders.org.api.domain.OnboardingModels.WarningRequest;
import com.defenders.org.api.security.AuthService;
import com.defenders.org.api.service.OnboardingService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OnboardingControllerTests {
    private static final String ADMIN = "Bearer admin-token";
    private static final String MENTOR = "Bearer mentor-token";

    private MockMvc mockMvc;
    private OnboardingService service;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        service = mock(OnboardingService.class);
        authService = mock(AuthService.class);
        when(authService.authenticate(ADMIN))
                .thenReturn(new Principal("admin-1", "admin", "", "Marta Soler"));
        when(authService.authenticate(MENTOR))
                .thenReturn(new Principal("mentor-1", "mentor", "mentor-1", "Laura Martí"));
        when(authService.authenticate("Bearer invalid"))
                .thenThrow(new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.UNAUTHORIZED, "Token no válido"));
        when(authService.login(any(LoginRequest.class)))
                .thenReturn(new LoginResponse("admin", "admin-1", "admin-token", ""));
        when(service.getStatuses()).thenReturn(List.of(new StatusOption("verified", "Verificado")));
        mockMvc = MockMvcBuilders.standaloneSetup(new OnboardingController(service, authService)).build();
    }

    @Test
    void loginDelegatesToAuthService() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dni\":\"12345678Z\",\"password\":\"Test1234!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("admin-token"))
                .andExpect(jsonPath("$.role").value("admin"));
    }

    @Test
    void requiresValidTokenOnProtectedReads() throws Exception {
        mockMvc.perform(get("/api/statuses"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/statuses").header(HttpHeaders.AUTHORIZATION, "Bearer invalid"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/statuses").header(HttpHeaders.AUTHORIZATION, ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].value").value("verified"));
    }

    @Test
    void onlyAdminCanChangeTaskStatus() throws Exception {
        mockMvc.perform(patch("/api/tasks/task-4/status")
                        .header(HttpHeaders.AUTHORIZATION, MENTOR)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"verified\"}"))
                .andExpect(status().isForbidden());

        when(service.updateTaskStatus(any(Principal.class), eq("task-4"), eq("verified")))
                .thenReturn(new com.defenders.org.api.domain.OnboardingModels.Task(
                        "task-4", "emp-1", "General", "Revisar", "Descripción", "verified", "2026-12-22"));
        mockMvc.perform(patch("/api/tasks/task-4/status")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"verified\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("verified"));
    }

    @Test
    void mentorsCanCreateWarnings() throws Exception {
        when(service.createWarning(any(Principal.class), any(WarningRequest.class)))
                .thenReturn(new Warning("w-1", "emp-1", "Reunión", "Revisar agenda", "info", "Laura"));

        mockMvc.perform(post("/api/warnings")
                        .header(HttpHeaders.AUTHORIZATION, MENTOR)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "employeeId": "emp-1",
                                  "title": "Reunión",
                                  "message": "Revisar agenda",
                                  "severity": "info"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.employeeId").value("emp-1"));

        mockMvc.perform(post("/api/warnings")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "employeeId": "emp-1",
                                  "title": "Reunión",
                                  "message": "Revisar agenda",
                                  "severity": "info"
                                }
                                """))
                .andExpect(status().isForbidden());
    }
}
