package com.example.anml.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice
public class CatalogClientExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(CatalogClientExceptionHandler.class);

    @ExceptionHandler(CatalogResourceNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, Object> handleNotFound(CatalogResourceNotFoundException ex) {
        log.warn("Ресурс у сервісі каталогу не знайдено: {}", ex.getMessage());
        return Map.of(
                "status", HttpStatus.NOT_FOUND.value(),
                "error", "Not Found",
                "message", ex.getMessage()
        );
    }

    @ExceptionHandler(CatalogServiceUnavailableException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public Map<String, Object> handleUnavailable(CatalogServiceUnavailableException ex) {
        log.warn("Сервіс каталогу недоступний або перевищив ліміт часу: {}", ex.getMessage());
        return Map.of(
                "status", HttpStatus.SERVICE_UNAVAILABLE.value(),
                "error", "Service Unavailable",
                "message", ex.getMessage()
        );
    }

    @ExceptionHandler(CatalogCallRejectedException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public Map<String, Object> handleRejected(CatalogCallRejectedException ex) {
        log.warn("Виклик до сервісу каталогу відхилено механізмом стійкості: {}", ex.getMessage());
        return Map.of(
                "status", HttpStatus.SERVICE_UNAVAILABLE.value(),
                "error", "Call Rejected",
                "message", ex.getMessage()
        );
    }
}
