package com.example.anml.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "app.catalog")
public record CatalogClientProperties(
        String transport,
        HttpProperties http,
        GrpcProperties grpc
) {

    public record HttpProperties(
            String baseUrl,
            Duration connectTimeout,
            Duration readTimeout
    ) {
    }

    public record GrpcProperties(
            String host,
            int port,
            Duration deadline
    ) {
    }
}
