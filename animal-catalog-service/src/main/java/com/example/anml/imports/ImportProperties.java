package com.example.anml.imports;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.import")
public record ImportProperties(String directory, int chunkSize, int skipLimit, String batchIdentity) {

    public static final String DEFAULT_DIRECTORY = "./imports";
    public static final String DEFAULT_IDENTITY = "BATCH_CSV_IMPORT";

    public ImportProperties {
        if (directory == null || directory.isBlank()) {
            directory = DEFAULT_DIRECTORY;
        }
        if (chunkSize <= 0) {
            throw new IllegalArgumentException("app.import.chunk-size має бути додатним, отримано: " + chunkSize);
        }
        if (skipLimit < 0) {
            throw new IllegalArgumentException("app.import.skip-limit не може бути від'ємним, отримано: " + skipLimit);
        }
        if (batchIdentity == null || batchIdentity.isBlank()) {
            batchIdentity = DEFAULT_IDENTITY;
        }
    }
}
