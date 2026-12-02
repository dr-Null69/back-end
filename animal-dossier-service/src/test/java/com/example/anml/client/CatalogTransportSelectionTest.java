package com.example.anml.client;

import com.example.anml.client.grpc.GrpcCatalogAdapter;
import com.example.anml.client.http.HttpCatalogAdapter;
import com.example.anml.config.CatalogClientConfig;
import com.example.anml.port.AnimalProfileLookup;
import com.example.anml.port.HabitatAnimalsLookup;
import com.example.anml.port.SpeciesSummaryLookup;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CatalogTransportSelectionTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(CatalogClientConfig.class);

    @Test
    void selectsHttpAdapterWhenConfigured() {
        runner.withPropertyValues(
                        "app.catalog.transport=http",
                        "app.catalog.http.base-url=http://localhost:8080",
                        "app.catalog.http.connect-timeout=2s",
                        "app.catalog.http.read-timeout=3s"
                )
                .run(context -> {
                    CatalogClientConfig.CatalogAdapterHolder holder =
                            context.getBean(CatalogClientConfig.CatalogAdapterHolder.class);
                    assertInstanceOf(HttpCatalogAdapter.class, holder.gateway());
                    assertNotNull(context.getBean(AnimalProfileLookup.class));
                    assertNotNull(context.getBean(HabitatAnimalsLookup.class));
                    assertNotNull(context.getBean(SpeciesSummaryLookup.class));
                });
    }

    @Test
    void selectsGrpcAdapterWhenConfigured() {
        runner.withPropertyValues(
                        "app.catalog.transport=grpc",
                        "app.catalog.grpc.host=localhost",
                        "app.catalog.grpc.port=9090",
                        "app.catalog.grpc.deadline=3s"
                )
                .run(context -> {
                    CatalogClientConfig.CatalogAdapterHolder holder =
                            context.getBean(CatalogClientConfig.CatalogAdapterHolder.class);
                    assertInstanceOf(GrpcCatalogAdapter.class, holder.gateway());
                    assertNotNull(context.getBean(AnimalProfileLookup.class));
                    assertNotNull(context.getBean(HabitatAnimalsLookup.class));
                    assertNotNull(context.getBean(SpeciesSummaryLookup.class));
                });
    }

    @Test
    void failsFastOnUnknownOrMissingTransportOrMissingTimeouts() {
        runner.withPropertyValues("app.catalog.transport=ftp")
                .run(context -> {
                    Throwable startupFailure = context.getStartupFailure();
                    assertNotNull(startupFailure);
                    assertInstanceOf(BeanCreationException.class, startupFailure);
                    assertInstanceOf(IllegalStateException.class, rootCause(startupFailure));
                });

        runner.withPropertyValues("app.catalog.transport=")
                .run(context -> {
                    Throwable startupFailure = context.getStartupFailure();
                    assertNotNull(startupFailure);
                    assertInstanceOf(IllegalStateException.class, rootCause(startupFailure));
                });

        runner.withPropertyValues(
                        "app.catalog.transport=http",
                        "app.catalog.http.base-url=http://localhost:8080",
                        "app.catalog.http.connect-timeout=0s",
                        "app.catalog.http.read-timeout=3s"
                )
                .run(context -> {
                    Throwable startupFailure = context.getStartupFailure();
                    assertNotNull(startupFailure);
                    assertInstanceOf(IllegalStateException.class, rootCause(startupFailure));
                });
    }

    @Test
    void applicationYamlDefinesEnvBackedAddressesAndExplicitTimeouts() throws IOException {
        String yaml = new ClassPathResource("application.yml").getContentAsString(StandardCharsets.UTF_8);
        assertTrue(yaml.contains("transport: ${CATALOG_TRANSPORT:http}"));
        assertTrue(yaml.contains("base-url: ${CATALOG_HTTP_BASE_URL:http://localhost:8080}"));
        assertTrue(yaml.contains("connect-timeout: ${CATALOG_HTTP_CONNECT_TIMEOUT:2s}"));
        assertTrue(yaml.contains("read-timeout: ${CATALOG_HTTP_READ_TIMEOUT:3s}"));
        assertTrue(yaml.contains("host: ${CATALOG_GRPC_HOST:localhost}"));
        assertTrue(yaml.contains("port: ${CATALOG_GRPC_PORT:9090}"));
        assertTrue(yaml.contains("deadline: ${CATALOG_GRPC_DEADLINE:3s}"));
    }

    private Throwable rootCause(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }
}
