package com.example.anml.exception;

public class CatalogResourceNotFoundException extends RuntimeException {

    public CatalogResourceNotFoundException(String message) {
        super(message);
    }

    public CatalogResourceNotFoundException(String message, Throwable cause) {
        super(message, cause);
    }
}
