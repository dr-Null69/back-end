package com.example.anml.client;

import com.example.anml.config.CatalogClientConfig;
import com.example.anml.config.CatalogClientProperties;
import com.example.anml.dto.AnimalDto;
import com.example.anml.dto.SpeciesSummaryDto;
import com.example.anml.exception.CatalogResourceNotFoundException;
import com.example.anml.exception.CatalogServiceUnavailableException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HttpCatalogAdapterTest {

    private HttpServer server;
    private int port;
    private CatalogGateway gateway;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        port = server.getAddress().getPort();

        server.createContext("/api/internal/catalog/animals/1", exchange ->
                respondJson(exchange, 200, """
                        {"id":1,"name":"Simba","species":"Lion","age":5,"habitat":"Savanna"}
                        """));

        server.createContext("/api/internal/catalog/habitats/Savanna/animals", exchange ->
                respondJson(exchange, 200, """
                        [
                          {"id":1,"name":"Simba","species":"Lion","age":5,"habitat":"Savanna"},
                          {"id":2,"name":"Nala","species":"Lion","age":4,"habitat":"Savanna"}
                        ]
                        """));

        server.createContext("/api/internal/catalog/species/Lion/summary", exchange ->
                respondJson(exchange, 200, """
                        {"species":"Lion","totalCount":2,"averageAge":4.5,"minAge":4,"maxAge":5,"habitats":["Savanna"]}
                        """));

        server.createContext("/api/internal/catalog/animals/404", exchange ->
                respondJson(exchange, 404, "{\"status\":404}"));

        server.createContext("/api/internal/catalog/animals/500", exchange ->
                respondJson(exchange, 500, "{\"status\":500}"));

        server.createContext("/api/internal/catalog/animals/999", exchange -> {
            try {
                Thread.sleep(800);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            respondJson(exchange, 200, """
                    {"id":999,"name":"Slow","species":"Turtle","age":80,"habitat":"Ocean"}
                    """);
        });

        server.start();
        gateway = createGateway(port, Duration.ofMillis(250));
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void declarativeHttpClientHandlesAllThreeBusinessActions() {
        AnimalDto animal = gateway.findById(1L);
        assertEquals(1L, animal.id());
        assertEquals("Simba", animal.name());

        List<AnimalDto> habitatAnimals = gateway.findByHabitat("Savanna");
        assertEquals(2, habitatAnimals.size());
        assertEquals("Nala", habitatAnimals.get(1).name());

        SpeciesSummaryDto summary = gateway.getSpeciesSummary("Lion");
        assertEquals("Lion", summary.species());
        assertEquals(2L, summary.totalCount());
        assertEquals(4.5, summary.averageAge());
        assertEquals(List.of("Savanna"), summary.habitats());
    }

    @Test
    void mapsHttp404Server500ReadTimeoutAndConnectionRefused() {
        assertThrows(CatalogResourceNotFoundException.class, () -> gateway.findById(404L));
        assertThrows(CatalogServiceUnavailableException.class, () -> gateway.findById(500L));
        assertThrows(CatalogServiceUnavailableException.class, () -> gateway.findById(999L));

        server.stop(0);
        assertThrows(CatalogServiceUnavailableException.class, () -> gateway.findById(1L));
    }

    private CatalogGateway createGateway(int targetPort, Duration readTimeout) {
        CatalogClientProperties properties = new CatalogClientProperties(
                "http",
                new CatalogClientProperties.HttpProperties(
                        "http://127.0.0.1:" + targetPort,
                        Duration.ofSeconds(1),
                        readTimeout
                ),
                null
        );
        return new CatalogClientConfig().createGateway(properties);
    }

    private void respondJson(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
