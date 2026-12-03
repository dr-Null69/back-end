package com.example.anml.config;

import com.example.anml.client.CatalogGateway;
import com.example.anml.client.grpc.GrpcCatalogAdapter;
import com.example.anml.client.http.AnimalCatalogHttpClient;
import com.example.anml.client.http.HttpCatalogAdapter;
import com.example.anml.client.resilience.ResilientAnimalProfileLookup;
import com.example.anml.client.resilience.ResilientHabitatAnimalsLookup;
import com.example.anml.client.resilience.ResilientSpeciesSummaryLookup;
import com.example.anml.port.AnimalProfileLookup;
import com.example.anml.port.HabitatAnimalsLookup;
import com.example.anml.port.SpeciesSummaryLookup;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

import java.time.Duration;
import java.util.Locale;

@Configuration
@EnableConfigurationProperties(CatalogClientProperties.class)
public class CatalogClientConfig {

    public static class CatalogAdapterHolder implements DisposableBean {

        private final CatalogGateway gateway;

        public CatalogAdapterHolder(CatalogGateway gateway) {
            this.gateway = gateway;
        }

        public CatalogGateway gateway() {
            return gateway;
        }

        @Override
        public void destroy() throws Exception {
            if (gateway instanceof DisposableBean disposable) {
                disposable.destroy();
            }
        }
    }

    @Bean
    public CatalogAdapterHolder catalogAdapterHolder(CatalogClientProperties properties) {
        return new CatalogAdapterHolder(createGateway(properties));
    }

    @Bean
    public AnimalProfileLookup animalProfileLookup(CatalogAdapterHolder holder) {
        return new ResilientAnimalProfileLookup(holder.gateway());
    }

    @Bean
    public HabitatAnimalsLookup habitatAnimalsLookup(CatalogAdapterHolder holder) {
        return new ResilientHabitatAnimalsLookup(holder.gateway());
    }

    @Bean
    public SpeciesSummaryLookup speciesSummaryLookup(CatalogAdapterHolder holder) {
        return new ResilientSpeciesSummaryLookup(holder.gateway());
    }

    public CatalogGateway createGateway(CatalogClientProperties properties) {
        if (properties == null || properties.transport() == null || properties.transport().isBlank()) {
            throw new IllegalStateException("Властивість 'app.catalog.transport' обов'язкова ('http' або 'grpc')");
        }
        String normalized = properties.transport().trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "http" -> createHttpAdapter(properties.http());
            case "grpc" -> createGrpcAdapter(properties.grpc());
            default -> throw new IllegalStateException(
                    "Невідомий транспорт 'app.catalog.transport': '" + properties.transport() + "'. Допустимі значення: 'http', 'grpc'"
            );
        };
    }

    private HttpCatalogAdapter createHttpAdapter(CatalogClientProperties.HttpProperties http) {
        if (http == null || http.baseUrl() == null || http.baseUrl().isBlank()) {
            throw new IllegalStateException("Для HTTP-транспорту обов'язкова властивість 'app.catalog.http.base-url'");
        }
        validatePositiveDuration(http.connectTimeout(), "app.catalog.http.connect-timeout");
        validatePositiveDuration(http.readTimeout(), "app.catalog.http.read-timeout");

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(http.connectTimeout());
        requestFactory.setReadTimeout(http.readTimeout());

        RestClient restClient = RestClient.builder()
                .baseUrl(http.baseUrl())
                .requestFactory(requestFactory)
                .build();

        AnimalCatalogHttpClient declarativeClient = HttpServiceProxyFactory
                .builderFor(RestClientAdapter.create(restClient))
                .build()
                .createClient(AnimalCatalogHttpClient.class);

        return new HttpCatalogAdapter(declarativeClient);
    }

    private GrpcCatalogAdapter createGrpcAdapter(CatalogClientProperties.GrpcProperties grpc) {
        if (grpc == null || grpc.host() == null || grpc.host().isBlank()) {
            throw new IllegalStateException("Для gRPC-транспорту обов'язкова властивість 'app.catalog.grpc.host'");
        }
        if (grpc.port() < 1 || grpc.port() > 65535) {
            throw new IllegalStateException("Для gRPC-транспорту порт 'app.catalog.grpc.port' має бути в межах 1..65535");
        }
        validatePositiveDuration(grpc.deadline(), "app.catalog.grpc.deadline");

        ManagedChannel channel = ManagedChannelBuilder
                .forAddress(grpc.host(), grpc.port())
                .usePlaintext()
                .build();

        return new GrpcCatalogAdapter(channel, grpc.deadline());
    }

    private void validatePositiveDuration(Duration duration, String propertyName) {
        if (duration == null || duration.isNegative() || duration.isZero()) {
            throw new IllegalStateException("Властивість '" + propertyName + "' має бути задана додатним значенням");
        }
    }
}
