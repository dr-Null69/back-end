package com.example.anml.grpc;

import com.example.anml.config.GrpcServerConfig;
import com.example.anml.dto.AnimalDto;
import com.example.anml.dto.SpeciesSummaryDto;
import com.example.anml.entity.Animal;
import com.example.anml.grpc.proto.AnimalCatalogGrpcServiceGrpc;
import com.example.anml.grpc.proto.AnimalIdRequest;
import com.example.anml.grpc.proto.AnimalResponse;
import com.example.anml.grpc.proto.HabitatAnimalsResponse;
import com.example.anml.grpc.proto.HabitatRequest;
import com.example.anml.grpc.proto.SpeciesRequest;
import com.example.anml.grpc.proto.SpeciesSummaryResponse;
import com.example.anml.mapper.AnimalMapper;
import com.example.anml.repository.AnimalRepository;
import com.example.anml.service.AnimalService;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AnimalCatalogGrpcServerTest {

    @Test
    void grpcServerIsDisabledByDefaultAndStartsStopsWhenEnabled() {
        ApplicationContextRunner runner = new ApplicationContextRunner()
                .withUserConfiguration(GrpcServerConfig.class)
                .withBean(AnimalService.class, () -> mock(AnimalService.class))
                .withBean(AnimalCatalogGrpcEndpoint.class);

        runner.run(context -> assertTrue(context.getBeansOfType(GrpcServerLifecycle.class).isEmpty()));

        runner.withPropertyValues("app.grpc.server.enabled=false")
                .run(context -> assertTrue(context.getBeansOfType(GrpcServerLifecycle.class).isEmpty()));

        AtomicReference<GrpcServerLifecycle> lifecycleRef = new AtomicReference<>();
        runner.withPropertyValues("app.grpc.server.enabled=true", "app.grpc.server.port=0")
                .run(context -> {
                    GrpcServerLifecycle lifecycle = context.getBean(GrpcServerLifecycle.class);
                    lifecycleRef.set(lifecycle);
                    assertTrue(lifecycle.isRunning());
                    assertTrue(lifecycle.getPort() > 0);
                });

        assertFalse(lifecycleRef.get().isRunning());
    }

    @Test
    void grpcEndpointServesAllThreeRpcMethodsAndMapsNotFound() throws InterruptedException {
        AnimalService animalService = mock(AnimalService.class);
        when(animalService.findById(1L)).thenReturn(new AnimalDto(1L, "Leo", "Lion", 5, "Savanna"));
        when(animalService.findByHabitat("Savanna")).thenReturn(List.of(
                new AnimalDto(1L, "Leo", "Lion", 5, "Savanna"),
                new AnimalDto(2L, "Zara", "Zebra", 4, "Savanna")
        ));
        when(animalService.getSpeciesSummary("Lion")).thenReturn(
                new SpeciesSummaryDto("Lion", 2, 5.5, 4, 7, List.of("Reserve", "Savanna"))
        );

        when(animalService.findById(404L))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "Тварину не знайдено"));
        when(animalService.findByHabitat("Arctic"))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "Середовище не знайдено"));
        when(animalService.getSpeciesSummary("Dragon"))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "Вид не знайдено"));

        GrpcServerLifecycle lifecycle = new GrpcServerLifecycle(0, new AnimalCatalogGrpcEndpoint(animalService));
        lifecycle.start();

        ManagedChannel channel = ManagedChannelBuilder
                .forAddress("localhost", lifecycle.getPort())
                .usePlaintext()
                .build();

        try {
            AnimalCatalogGrpcServiceGrpc.AnimalCatalogGrpcServiceBlockingStub stub =
                    AnimalCatalogGrpcServiceGrpc.newBlockingStub(channel).withDeadlineAfter(3, TimeUnit.SECONDS);

            AnimalResponse animal = stub.getAnimalById(AnimalIdRequest.newBuilder().setId(1L).build());
            assertEquals(1L, animal.getId());
            assertEquals("Leo", animal.getName());
            assertEquals("Lion", animal.getSpecies());
            assertEquals(5, animal.getAge());
            assertEquals("Savanna", animal.getHabitat());

            HabitatAnimalsResponse habitatAnimals = stub.getAnimalsByHabitat(
                    HabitatRequest.newBuilder().setHabitat("Savanna").build()
            );
            assertEquals(2, habitatAnimals.getAnimalsCount());
            assertEquals("Zara", habitatAnimals.getAnimals(1).getName());

            SpeciesSummaryResponse summary = stub.getSpeciesSummary(
                    SpeciesRequest.newBuilder().setSpecies("Lion").build()
            );
            assertEquals("Lion", summary.getSpecies());
            assertEquals(2L, summary.getTotalCount());
            assertEquals(5.5, summary.getAverageAge());
            assertEquals(4, summary.getMinAge());
            assertEquals(7, summary.getMaxAge());
            assertEquals(List.of("Reserve", "Savanna"), summary.getHabitatsList());

            StatusRuntimeException missingAnimal = assertThrows(
                    StatusRuntimeException.class,
                    () -> stub.getAnimalById(AnimalIdRequest.newBuilder().setId(404L).build())
            );
            assertEquals(Status.Code.NOT_FOUND, missingAnimal.getStatus().getCode());

            StatusRuntimeException missingHabitat = assertThrows(
                    StatusRuntimeException.class,
                    () -> stub.getAnimalsByHabitat(HabitatRequest.newBuilder().setHabitat("Arctic").build())
            );
            assertEquals(Status.Code.NOT_FOUND, missingHabitat.getStatus().getCode());

            StatusRuntimeException missingSpecies = assertThrows(
                    StatusRuntimeException.class,
                    () -> stub.getSpeciesSummary(SpeciesRequest.newBuilder().setSpecies("Dragon").build())
            );
            assertEquals(Status.Code.NOT_FOUND, missingSpecies.getStatus().getCode());
        } finally {
            channel.shutdownNow();
            channel.awaitTermination(3, TimeUnit.SECONDS);
            lifecycle.stop();
        }
    }

    @Test
    void animalServiceFindByHabitatAndSpeciesSummaryComputeResultsAndThrowNotFoundWhenEmpty() {
        AnimalRepository repository = mock(AnimalRepository.class);
        AnimalMapper mapper = mock(AnimalMapper.class);
        AnimalService service = new AnimalService(repository, mapper, null);

        Animal leo = buildAnimal(1L, "Leo", "Lion", 4, "Savanna");
        Animal mufasa = buildAnimal(2L, "Mufasa", "Lion", 7, "Reserve");
        AnimalDto leoDto = new AnimalDto(1L, "Leo", "Lion", 4, "Savanna");

        when(repository.findByHabitatIgnoreCase("Savanna")).thenReturn(List.of(leo));
        when(mapper.toDto(leo)).thenReturn(leoDto);
        when(repository.findByHabitatIgnoreCase("Arctic")).thenReturn(List.of());

        List<AnimalDto> foundByHabitat = service.findByHabitat(" Savanna ");
        assertEquals(List.of(leoDto), foundByHabitat);

        ResponseStatusException habitatNotFound = assertThrows(
                ResponseStatusException.class,
                () -> service.findByHabitat("Arctic")
        );
        assertEquals(HttpStatus.NOT_FOUND.value(), habitatNotFound.getStatusCode().value());

        when(repository.findBySpeciesIgnoreCase("Lion")).thenReturn(List.of(leo, mufasa));
        when(repository.findBySpeciesIgnoreCase("Unknown")).thenReturn(List.of());

        SpeciesSummaryDto summary = service.getSpeciesSummary(" Lion ");
        assertEquals("Lion", summary.species());
        assertEquals(2L, summary.totalCount());
        assertEquals(5.5, summary.averageAge());
        assertEquals(4, summary.minAge());
        assertEquals(7, summary.maxAge());
        assertEquals(List.of("Reserve", "Savanna"), summary.habitats());

        ResponseStatusException speciesNotFound = assertThrows(
                ResponseStatusException.class,
                () -> service.getSpeciesSummary("Unknown")
        );
        assertEquals(HttpStatus.NOT_FOUND.value(), speciesNotFound.getStatusCode().value());
    }

    private Animal buildAnimal(Long id, String name, String species, Integer age, String habitat) {
        Animal animal = new Animal();
        animal.setId(id);
        animal.setName(name);
        animal.setSpecies(species);
        animal.setAge(age);
        animal.setHabitat(habitat);
        return animal;
    }
}
