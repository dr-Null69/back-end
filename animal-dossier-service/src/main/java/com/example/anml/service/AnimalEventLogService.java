package com.example.anml.service;

import com.example.anml.event.AnimalEventDto;
import com.example.anml.event.AnimalEventType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
public class AnimalEventLogService {

    private static final Logger log = LoggerFactory.getLogger(AnimalEventLogService.class);

    public record AnimalActivitySummary(
            Long animalId,
            String name,
            String species,
            String habitat,
            String status,
            AnimalEventType lastEventType,
            int processedEventsCount,
            Instant lastUpdatedAt
    ) {
    }

    private final Set<String> processedEventIds = ConcurrentHashMap.newKeySet();
    private final List<AnimalEventDto> processedEvents = new CopyOnWriteArrayList<>();
    private final ConcurrentHashMap<Long, AnimalActivitySummary> animalSummaries = new ConcurrentHashMap<>();

    public boolean processEvent(AnimalEventDto event) {
        if (event == null || event.eventId() == null || event.eventId().isBlank()) {
            throw new IllegalArgumentException("Подія AnimalEventDto має містити непорожній eventId");
        }
        if (!processedEventIds.add(event.eventId())) {
            log.info("Дублікат події eventId={} проігноровано (ідемпотентна обробка)", event.eventId());
            return false;
        }

        processedEvents.add(event);
        animalSummaries.compute(event.animalId(), (id, existing) -> buildUpdatedSummary(existing, event));
        log.info("Оброблено подію {} (eventId={}, animalId={})",
                event.eventType(), event.eventId(), event.animalId());
        return true;
    }

    public List<AnimalEventDto> getAllEvents() {
        return List.copyOf(processedEvents);
    }

    public List<AnimalEventDto> getEventsForAnimal(Long animalId) {
        return processedEvents.stream()
                .filter(e -> animalId.equals(e.animalId()))
                .toList();
    }

    public Optional<AnimalActivitySummary> getAnimalSummary(Long animalId) {
        return Optional.ofNullable(animalSummaries.get(animalId));
    }

    public Collection<AnimalActivitySummary> getAllSummaries() {
        return List.copyOf(animalSummaries.values());
    }

    public void clear() {
        processedEventIds.clear();
        processedEvents.clear();
        animalSummaries.clear();
    }

    private AnimalActivitySummary buildUpdatedSummary(AnimalActivitySummary existing, AnimalEventDto event) {
        String status = switch (event.eventType()) {
            case ANIMAL_CREATED -> "ACTIVE";
            case ANIMAL_UPDATED -> "UPDATED";
            case ANIMAL_DELETED -> "ARCHIVED";
        };
        String name = event.name() != null ? event.name() : (existing != null ? existing.name() : null);
        String species = event.species() != null ? event.species() : (existing != null ? existing.species() : null);
        String habitat = event.habitat() != null ? event.habitat() : (existing != null ? existing.habitat() : null);
        int count = existing != null ? existing.processedEventsCount() + 1 : 1;
        Instant updatedAt = event.occurredAt() != null ? event.occurredAt() : Instant.now();

        return new AnimalActivitySummary(
                event.animalId(),
                name,
                species,
                habitat,
                status,
                event.eventType(),
                count,
                updatedAt
        );
    }
}
