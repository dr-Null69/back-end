package com.example.anml.audit;

import java.time.Instant;

public record AnimalRevisionDto(
        int revisionNumber,
        String revisionType,
        String author,
        Instant revisionTimestamp,
        Long animalId,
        String name,
        String species,
        Integer age,
        String habitat,
        Instant createdAt,
        String createdBy,
        Instant updatedAt,
        String updatedBy
) {
}
