package com.example.anml.grpc;

import com.example.anml.dto.AnimalDto;
import com.example.anml.dto.SpeciesSummaryDto;
import com.example.anml.grpc.proto.AnimalCatalogGrpcServiceGrpc;
import com.example.anml.grpc.proto.AnimalIdRequest;
import com.example.anml.grpc.proto.AnimalResponse;
import com.example.anml.grpc.proto.HabitatAnimalsResponse;
import com.example.anml.grpc.proto.HabitatRequest;
import com.example.anml.grpc.proto.SpeciesRequest;
import com.example.anml.grpc.proto.SpeciesSummaryResponse;
import com.example.anml.service.AnimalService;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.function.Supplier;

@Component
public class AnimalCatalogGrpcEndpoint extends AnimalCatalogGrpcServiceGrpc.AnimalCatalogGrpcServiceImplBase {

    private final AnimalService animalService;

    public AnimalCatalogGrpcEndpoint(AnimalService animalService) {
        this.animalService = animalService;
    }

    @Override
    public void getAnimalById(AnimalIdRequest request, StreamObserver<AnimalResponse> responseObserver) {
        executeUnary(responseObserver, () -> toAnimalResponse(animalService.findById(request.getId())));
    }

    @Override
    public void getAnimalsByHabitat(HabitatRequest request, StreamObserver<HabitatAnimalsResponse> responseObserver) {
        executeUnary(responseObserver, () -> {
            List<AnimalDto> animals = animalService.findByHabitat(request.getHabitat());
            return HabitatAnimalsResponse.newBuilder()
                    .addAllAnimals(animals.stream().map(this::toAnimalResponse).toList())
                    .build();
        });
    }

    @Override
    public void getSpeciesSummary(SpeciesRequest request, StreamObserver<SpeciesSummaryResponse> responseObserver) {
        executeUnary(responseObserver, () -> toSpeciesSummaryResponse(animalService.getSpeciesSummary(request.getSpecies())));
    }

    private <T> void executeUnary(StreamObserver<T> responseObserver, Supplier<T> action) {
        try {
            T response = action.get();
            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (ResponseStatusException ex) {
            Status status = mapHttpStatusToGrpc(ex.getStatusCode().value());
            String description = ex.getReason() != null ? ex.getReason() : ex.getMessage();
            responseObserver.onError(status.withDescription(description).asRuntimeException());
        } catch (Exception ex) {
            responseObserver.onError(Status.INTERNAL
                    .withDescription(ex.getMessage() != null ? ex.getMessage() : "Внутрішня помилка gRPC-сервера")
                    .withCause(ex)
                    .asRuntimeException());
        }
    }

    private Status mapHttpStatusToGrpc(int httpStatus) {
        if (httpStatus == HttpStatus.NOT_FOUND.value()) {
            return Status.NOT_FOUND;
        }
        if (httpStatus == HttpStatus.BAD_REQUEST.value()) {
            return Status.INVALID_ARGUMENT;
        }
        return Status.INTERNAL;
    }

    private AnimalResponse toAnimalResponse(AnimalDto dto) {
        return AnimalResponse.newBuilder()
                .setId(dto.id() != null ? dto.id() : 0L)
                .setName(safeString(dto.name()))
                .setSpecies(safeString(dto.species()))
                .setAge(dto.age() != null ? dto.age() : 0)
                .setHabitat(safeString(dto.habitat()))
                .build();
    }

    private SpeciesSummaryResponse toSpeciesSummaryResponse(SpeciesSummaryDto summary) {
        return SpeciesSummaryResponse.newBuilder()
                .setSpecies(safeString(summary.species()))
                .setTotalCount(summary.totalCount())
                .setAverageAge(summary.averageAge())
                .setMinAge(summary.minAge())
                .setMaxAge(summary.maxAge())
                .addAllHabitats(summary.habitats() != null ? summary.habitats() : List.of())
                .build();
    }

    private String safeString(String value) {
        return value != null ? value : "";
    }
}
