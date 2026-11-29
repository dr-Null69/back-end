package com.example.anml.event;

import java.time.Instant;

public record AnimalEventDto(
        String eventId,
        AnimalEventType eventType,
        Long animalId,
        String name,
        String species,
        Integer age,
        String habitat,
        Instant occurredAt
) {
}
