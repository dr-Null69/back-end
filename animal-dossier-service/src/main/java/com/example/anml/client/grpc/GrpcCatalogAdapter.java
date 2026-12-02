package com.example.anml.client.grpc;

import com.example.anml.client.CatalogGateway;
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
import io.grpc.ManagedChannel;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.springframework.beans.factory.DisposableBean;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public class GrpcCatalogAdapter implements CatalogGateway, DisposableBean {

    private final ManagedChannel channel;
    private final Duration deadline;

    public GrpcCatalogAdapter(ManagedChannel channel, Duration deadline) {
        this.channel = Objects.requireNonNull(channel, "ManagedChannel є обов'язковим");
        if (deadline == null || deadline.isNegative() || deadline.isZero()) {
            throw new IllegalArgumentException("gRPC deadline має бути додатним");
        }
        this.deadline = deadline;
    }

    @Override
    public AnimalDto findById(Long animalId) {
        if (animalId == null) {
            throw new CatalogServiceUnavailableException("Ідентифікатор тварини для gRPC-виклику є null");
        }
        AnimalResponse response = execute(
                () -> blockingStub().getAnimalById(AnimalIdRequest.newBuilder().setId(animalId).build()),
                "Тварину з id=" + animalId + " не знайдено в каталозі",
                "gRPC-запит профілю тварини id=" + animalId
        );
        return toAnimalDto(response);
    }

    @Override
    public List<AnimalDto> findByHabitat(String habitat) {
        String value = habitat != null ? habitat : "";
        HabitatAnimalsResponse response = execute(
                () -> blockingStub().getAnimalsByHabitat(HabitatRequest.newBuilder().setHabitat(value).build()),
                "Тварин у середовищі '" + value + "' не знайдено в каталозі",
                "gRPC-запит тварин для середовища '" + value + "'"
        );
        return response.getAnimalsList().stream()
                .map(this::toAnimalDto)
                .toList();
    }

    @Override
    public SpeciesSummaryDto getSpeciesSummary(String species) {
        String value = species != null ? species : "";
        SpeciesSummaryResponse response = execute(
                () -> blockingStub().getSpeciesSummary(SpeciesRequest.newBuilder().setSpecies(value).build()),
                "Зведення для виду '" + value + "' не знайдено в каталозі",
                "gRPC-запит статистики виду '" + value + "'"
        );
        return new SpeciesSummaryDto(
                response.getSpecies(),
                response.getTotalCount(),
                response.getAverageAge(),
                response.getMinAge(),
                response.getMaxAge(),
                List.copyOf(response.getHabitatsList())
        );
    }

    private AnimalCatalogGrpcServiceGrpc.AnimalCatalogGrpcServiceBlockingStub blockingStub() {
        return AnimalCatalogGrpcServiceGrpc.newBlockingStub(channel)
                .withDeadlineAfter(deadline.toMillis(), TimeUnit.MILLISECONDS);
    }

    private <T> T execute(Supplier<T> call, String notFoundMessage, String operationDescription) {
        try {
            return call.get();
        } catch (StatusRuntimeException ex) {
            if (ex.getStatus().getCode() == Status.Code.NOT_FOUND) {
                throw new CatalogResourceNotFoundException(notFoundMessage, ex);
            }
            throw new CatalogServiceUnavailableException(
                    operationDescription + " завершився статусом gRPC " + ex.getStatus().getCode(),
                    ex
            );
        }
    }

    private AnimalDto toAnimalDto(AnimalResponse response) {
        return new AnimalDto(
                response.getId(),
                response.getName(),
                response.getSpecies(),
                response.getAge(),
                response.getHabitat()
        );
    }

    @Override
    public void destroy() {
        channel.shutdown();
        try {
            if (!channel.awaitTermination(5, TimeUnit.SECONDS)) {
                channel.shutdownNow();
            }
        } catch (InterruptedException ex) {
            channel.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
