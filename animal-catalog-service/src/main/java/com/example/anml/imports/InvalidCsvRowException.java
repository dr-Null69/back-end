package com.example.anml.imports;

public class InvalidCsvRowException extends RuntimeException {

    private final int lineNumber;
    private final String reason;

    public InvalidCsvRowException(int lineNumber, String reason) {
        super("Рядок " + lineNumber + ": " + reason);
        this.lineNumber = lineNumber;
        this.reason = reason;
    }

    public int getLineNumber() {
        return lineNumber;
    }

    public String getReason() {
        return reason;
    }
}
