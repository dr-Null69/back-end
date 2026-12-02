package com.example.anml.client;

import com.example.anml.config.CatalogClientConfig;
import com.example.anml.config.CatalogClientProperties;
import com.example.anml.dto.AnimalDto;
import com.example.anml.dto.SpeciesSummaryDto;
import com.example.anml.exception.CatalogResourceNotFoundException;
import com.example.anml.exception.CatalogServiceUnavailableException;
import com.example.anml.grpc.proto.AnimalCatalogGrpcServiceGrpc;
import com.example.anml.grpc.proto.AnimalIdRequest;
import com.example.anml.grpc.proto.AnimalResponse;
import com.example.anml.grpc.proto.HabitatAnimalsResponse;
import com.example.anml.grpc.proto.HabitatRequest;
import com.example.anml.grpc.proto.SpeciesRequest;
import com.example.anml.grpc.proto.SpeciesSummaryResponse;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.DisposableBean;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GrpcCatalogAdapterTest {

    private Server server;
    private CatalogGateway gateway;

    @BeforeEach
    void setUp() throws IOException {
        server = ServerBuilder.forPort(0)
                .addService(new FakeCatalogGrpcService())
                .build()
                .start();

        CatalogClientProperties properties = new CatalogClientProperties(
                "grpc",
                null,
                new CatalogClientProperties.GrpcProperties("127.0.0.1", server.getPort(), Duration.ofSeconds(3))
        );
        gateway = new CatalogClientConfig().createGateway(properties);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (gateway instanceof DisposableBean disposable) {
            disposable.destroy();
        }
        if (server != null && !server.isTerminated()) {
            server.shutdownNow();
            server.awaitTermination(3, TimeUnit.SECONDS);
        }
    }

    @Test
    void grpcAdapterHandlesAllThreeBusinessActions() {
        AnimalDto animal = gateway.findById(1L);
        assertEquals(1L, animal.id());
        assertEquals("Simba", animal.name());
        assertEquals("Savanna", animal.habitat());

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
    void mapsGrpcNotFoundDeadlineExceededInternalAndUnavailable() throws Exception {
        assertThrows(CatalogResourceNotFoundException.class, () -> gateway.findById(404L));
        assertThrows(CatalogResourceNotFoundException.class, () -> gateway.findByHabitat("Arctic"));
        assertThrows(CatalogResourceNotFoundException.class, () -> gateway.getSpeciesSummary("Dragon"));

        CatalogServiceUnavailableException internalEx = assertThrows(
                CatalogServiceUnavailableException.class,
                () -> gateway.findById(500L)
        );
        assertInstanceOf(StatusRuntimeException.class, internalEx.getCause());
        assertEquals(Status.Code.INTERNAL, ((StatusRuntimeException) internalEx.getCause()).getStatus().getCode());

        CatalogClientProperties shortDeadlineProps = new CatalogClientProperties(
                "grpc",
                null,
                new CatalogClientProperties.GrpcProperties("127.0.0.1", server.getPort(), Duration.ofMillis(250))
        );
        CatalogGateway shortDeadlineGateway = new CatalogClientConfig().createGateway(shortDeadlineProps);
        try {
            CatalogServiceUnavailableException deadlineEx = assertThrows(
                    CatalogServiceUnavailableException.class,
                    () -> shortDeadlineGateway.findById(999L)
            );
            assertInstanceOf(StatusRuntimeException.class, deadlineEx.getCause());
            assertEquals(Status.Code.DEADLINE_EXCEEDED, ((StatusRuntimeException) deadlineEx.getCause()).getStatus().getCode());
        } finally {
            if (shortDeadlineGateway instanceof DisposableBean disposable) {
                disposable.destroy();
            }
        }

        server.shutdownNow();
        server.awaitTermination(3, TimeUnit.SECONDS);

        assertThrows(CatalogServiceUnavailableException.class, () -> gateway.findById(1L));
    }

    private static class FakeCatalogGrpcService extends AnimalCatalogGrpcServiceGrpc.AnimalCatalogGrpcServiceImplBase {

        @Override
        public void getAnimalById(AnimalIdRequest request, StreamObserver<AnimalResponse> responseObserver) {
            if (request.getId() == 404L) {
                responseObserver.onError(Status.NOT_FOUND.withDescription("Missing").asRuntimeException());
                return;
            }
            if (request.getId() == 500L) {
                responseObserver.onError(Status.INTERNAL.withDescription("Boom").asRuntimeException());
                return;
            }
            if (request.getId() == 999L) {
                try {
                    Thread.sleep(900);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                responseObserver.onNext(AnimalResponse.newBuilder().setId(999L).build());
                responseObserver.onCompleted();
                return;
            }
            responseObserver.onNext(AnimalResponse.newBuilder()
                    .setId(1L)
                    .setName("Simba")
                    .setSpecies("Lion")
                    .setAge(5)
                    .setHabitat("Savanna")
                    .build());
            responseObserver.onCompleted();
        }

        @Override
        public void getAnimalsByHabitat(HabitatRequest request, StreamObserver<HabitatAnimalsResponse> responseObserver) {
            if ("Arctic".equals(request.getHabitat())) {
                responseObserver.onError(Status.NOT_FOUND.withDescription("No animals").asRuntimeException());
                return;
            }
            responseObserver.onNext(HabitatAnimalsResponse.newBuilder()
                    .addAnimals(AnimalResponse.newBuilder()
                            .setId(1L).setName("Simba").setSpecies("Lion").setAge(5).setHabitat("Savanna"))
                    .addAnimals(AnimalResponse.newBuilder()
                            .setId(2L).setName("Nala").setSpecies("Lion").setAge(4).setHabitat("Savanna"))
                    .build());
            responseObserver.onCompleted();
        }

        @Override
        public void getSpeciesSummary(SpeciesRequest request, StreamObserver<SpeciesSummaryResponse> responseObserver) {
            if ("Dragon".equals(request.getSpecies())) {
                responseObserver.onError(Status.NOT_FOUND.withDescription("No species").asRuntimeException());
                return;
            }
            responseObserver.onNext(SpeciesSummaryResponse.newBuilder()
                    .setSpecies("Lion")
                    .setTotalCount(2L)
                    .setAverageAge(4.5)
                    .setMinAge(4)
                    .setMaxAge(5)
                    .addHabitats("Savanna")
                    .build());
            responseObserver.onCompleted();
        }
    }
}
