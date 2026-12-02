package com.example.anml.config;

import com.example.anml.grpc.AnimalCatalogGrpcEndpoint;
import com.example.anml.grpc.GrpcServerLifecycle;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(GrpcServerProperties.class)
public class GrpcServerConfig {

    @Bean
    @ConditionalOnProperty(name = "app.grpc.server.enabled", havingValue = "true", matchIfMissing = false)
    public GrpcServerLifecycle grpcServerLifecycle(GrpcServerProperties properties,
                                                   AnimalCatalogGrpcEndpoint endpoint) {
        return new GrpcServerLifecycle(properties.port(), endpoint);
    }
}
