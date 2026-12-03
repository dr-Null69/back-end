package com.example.anml.exception;

public class CatalogCallRejectedException extends RuntimeException {

    public CatalogCallRejectedException(String message) {
        super(message);
    }

    public CatalogCallRejectedException(String message, Throwable cause) {
        super(message, cause);
    }
}
