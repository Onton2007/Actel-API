package com.defenders.org.api.controller;

import com.defenders.org.api.domain.OnboardingModels.Employee;
import com.defenders.org.api.domain.OnboardingModels.LoginRequest;
import com.defenders.org.api.domain.OnboardingModels.LoginResponse;
import com.defenders.org.api.domain.OnboardingModels.Principal;
import com.defenders.org.api.domain.OnboardingModels.StatusOption;
import com.defenders.org.api.domain.OnboardingModels.StatusUpdate;
import com.defenders.org.api.domain.OnboardingModels.Task;
import com.defenders.org.api.domain.OnboardingModels.ViewConfig;
import com.defenders.org.api.domain.OnboardingModels.Warning;
import com.defenders.org.api.domain.OnboardingModels.WarningRequest;
import com.defenders.org.api.security.AuthService;
import com.defenders.org.api.service.OnboardingService;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class OnboardingController {
    private final OnboardingService onboardingService;
    private final AuthService authService;

    public OnboardingController(OnboardingService onboardingService, AuthService authService) {
        this.onboardingService = onboardingService;
        this.authService = authService;
    }

    @PostMapping("/auth/login")
    public LoginResponse login(@RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @GetMapping("/employees")
    public List<Employee> getEmployees(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestParam(required = false) String mentorId) {
        return onboardingService.getEmployees(authenticate(authorization), mentorId);
    }

    @GetMapping("/tasks")
    public List<Task> getTasks(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestParam(required = false) String employeeId) {
        return onboardingService.getTasks(authenticate(authorization), employeeId);
    }

    @GetMapping("/statuses")
    public List<StatusOption> getStatuses(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        authenticate(authorization);
        return onboardingService.getStatuses();
    }

    @GetMapping("/warnings")
    public List<Warning> getWarnings(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestParam(required = false) String employeeId) {
        return onboardingService.getWarnings(authenticate(authorization), employeeId);
    }

    @PostMapping("/warnings")
    public ResponseEntity<Warning> createWarning(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestBody WarningRequest request) {
        Principal principal = requireRole(authorization, "mentor");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(onboardingService.createWarning(principal, request));
    }

    @DeleteMapping("/warnings/{warningId}")
    public ResponseEntity<Void> deleteWarning(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable String warningId) {
        Principal principal = requireRole(authorization, "mentor");
        onboardingService.deleteWarning(principal, warningId);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/tasks/{taskId}/status")
    public Task updateTaskStatus(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable String taskId,
            @RequestBody StatusUpdate update) {
        Principal principal = requireRole(authorization, "admin");
        if (update == null || update.status() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El estado es obligatorio.");
        }
        return onboardingService.updateTaskStatus(principal, taskId, update.status());
    }

    @GetMapping("/view-config")
    public ViewConfig getViewConfig(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        authenticate(authorization);
        return onboardingService.getViewConfig();
    }

    @PatchMapping("/view-config")
    public ViewConfig updateViewConfig(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestBody ViewConfig update) {
        requireRole(authorization, "admin");
        return onboardingService.updateViewConfig(update);
    }

    private Principal authenticate(String authorization) {
        Principal principal = authService.authenticate(authorization);
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Se requiere una sesión válida.");
        }
        return principal;
    }

    private Principal requireRole(String authorization, String requiredRole) {
        Principal principal = authenticate(authorization);
        if (!requiredRole.equals(principal.role())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Esta operación requiere el rol " + requiredRole + ".");
        }
        return principal;
    }
}
