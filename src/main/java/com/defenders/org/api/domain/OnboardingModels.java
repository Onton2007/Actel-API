package com.defenders.org.api.domain;

public final class OnboardingModels {
    private OnboardingModels() {
    }

    public record Employee(
            String id,
            String name,
            String department,
            String mentor,
            String mentorId,
            String documentId) {
    }

    public record Task(
            String id,
            String employeeId,
            String group,
            String name,
            String description,
            String status,
            String dueDate) {
    }

    public record Warning(
            String id,
            String employeeId,
            String title,
            String message,
            String severity,
            String createdBy) {
    }

    public record ViewConfig(
            String welcomeText,
            String theme,
            boolean showWarnings) {
    }

    public record StatusOption(String value, String label) {
    }

    public record StatusUpdate(String status) {
    }

    public record WarningRequest(
            String employeeId,
            String title,
            String message,
            String severity) {
    }

    public record LoginRequest(String dni, String password) {
    }

    public record LoginResponse(
            String role,
            String employeeId,
            String token,
            String mentorId) {
    }

    public record Principal(
            String userId,
            String role,
            String mentorId,
            String name) {
    }

}
