package com.example.anml.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.grpc.server")
public record GrpcServerProperties(boolean enabled, int port) {

    public GrpcServerProperties {
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("Порт gRPC-сервера має бути в діапазоні 0..65535, отримано: " + port);
        }
    }
}
