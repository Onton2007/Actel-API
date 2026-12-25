package com.defenders.org.api.controller;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

/** Devuelve errores con un mensaje legible para el cliente del frontend. */
@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handle(ResponseStatusException error) {
        String message = error.getReason() != null
                ? error.getReason()
                : "Error HTTP " + error.getStatusCode().value();
        return ResponseEntity.status(error.getStatusCode())
                .body(Map.of("status", error.getStatusCode().value(), "message", message));
    }
}
