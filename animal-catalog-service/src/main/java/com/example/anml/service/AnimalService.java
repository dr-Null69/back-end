package com.example.anml.service;

import com.example.anml.dto.AnimalDto;
import com.example.anml.dto.SpeciesSummaryDto;
import com.example.anml.entity.Animal;
import com.example.anml.event.AnimalEventDto;
import com.example.anml.event.AnimalEventType;
import com.example.anml.mapper.AnimalMapper;
import com.example.anml.repository.AnimalRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.example.anml.aop.NormalizeAnimalOutput;
import com.example.anml.aop.RateLimit;
import com.example.anml.aop.RetryOnFailure;

import java.time.Instant;
import java.util.Collections;
import java.util.IntSummaryStatistics;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
@Transactional
public class AnimalService {

    private final AnimalRepository animalRepository;
    private final AnimalMapper animalMapper;
    private final ApplicationEventPublisher eventPublisher;

    public AnimalService(AnimalRepository animalRepository,
                         AnimalMapper animalMapper,
                         ApplicationEventPublisher eventPublisher) {
        this.animalRepository = animalRepository;
        this.animalMapper = animalMapper;
        this.eventPublisher = eventPublisher;
    }

    @RetryOnFailure(maxAttempts = 3)
    @Transactional(readOnly = true)
    public List<AnimalDto> findAll() {
        List<Animal> animals = animalRepository.findAll();
        if (animals == null || animals.isEmpty()) {
            return Collections.emptyList();
        }
        return animals.stream()
                .map(animalMapper::toDto)
                .toList();
    }

    @NormalizeAnimalOutput
    @Transactional(readOnly = true)
    public AnimalDto findById(Long id) {
        if (id == null || id <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ID тварини має бути додатним числом");
        }
        Animal animal = animalRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Тварину з id=" + id + " не знайдено"));
        return animalMapper.toDto(animal);
    }
    @Transactional(readOnly = true)
    public AnimalDto findByIdViaSelfInvocation(Long id) {
        return this.findById(id);
    }

    @Transactional(readOnly = true)
    public List<AnimalDto> findByHabitat(String habitat) {
        if (habitat == null || habitat.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Середовище проживання не може бути порожнім");
        }
        List<Animal> animals = animalRepository.findByHabitatIgnoreCase(habitat.trim());
        if (animals == null || animals.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Тварин у середовищі '" + habitat.trim() + "' не знайдено"
            );
        }
        return animals.stream()
                .map(animalMapper::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public SpeciesSummaryDto getSpeciesSummary(String species) {
        if (species == null || species.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Вид тварини не може бути порожнім");
        }
        String normalizedSpecies = species.trim();
        List<Animal> animals = animalRepository.findBySpeciesIgnoreCase(normalizedSpecies);
        if (animals == null || animals.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Тварин виду '" + normalizedSpecies + "' не знайдено"
            );
        }
        IntSummaryStatistics ageStats = animals.stream()
                .map(Animal::getAge)
                .filter(Objects::nonNull)
                .mapToInt(Integer::intValue)
                .summaryStatistics();
        List<String> habitats = animals.stream()
                .map(Animal::getHabitat)
                .filter(h -> h != null && !h.isBlank())
                .distinct()
                .sorted()
                .toList();
        String canonicalSpecies = animals.get(0).getSpecies() != null
                ? animals.get(0).getSpecies()
                : normalizedSpecies;
        return new SpeciesSummaryDto(
                canonicalSpecies,
                animals.size(),
                ageStats.getCount() > 0 ? ageStats.getAverage() : 0.0,
                ageStats.getCount() > 0 ? ageStats.getMin() : 0,
                ageStats.getCount() > 0 ? ageStats.getMax() : 0,
                habitats
        );
    }

    public AnimalDto create(AnimalDto dto) {
        validateAnimalDto(dto);
        Animal animal = animalMapper.toEntity(dto);
        animal.setId(null);
        Animal saved = animalRepository.save(animal);
        AnimalDto result = animalMapper.toDto(saved);
        publishAnimalEvent(AnimalEventType.ANIMAL_CREATED, result);
        return result;
    }

    public AnimalDto update(Long id, AnimalDto dto) {
        if (id == null || id <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ID тварини має бути додатним числом");
        }
        validateAnimalDto(dto);
        Animal existing = animalRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Тварину з id=" + id + " не знайдено"));
        animalMapper.updateEntityFromDto(dto, existing);
        Animal saved = animalRepository.save(existing);
        AnimalDto result = animalMapper.toDto(saved);
        publishAnimalEvent(AnimalEventType.ANIMAL_UPDATED, result);
        return result;
    }

    @PreAuthorize("hasRole('ADMIN')")
    public void delete(Long id) {
        if (id == null || id <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ID тварини має бути додатним числом");
        }
        if (!animalRepository.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Тварину з id=" + id + " не знайдено");
        }
        animalRepository.deleteById(id);
        publishAnimalEvent(AnimalEventType.ANIMAL_DELETED, new AnimalDto(id, null, null, null, null));
    }

    private void publishAnimalEvent(AnimalEventType eventType, AnimalDto dto) {
        if (eventPublisher == null) {
            return;
        }
        AnimalEventDto event = new AnimalEventDto(
                UUID.randomUUID().toString(),
                eventType,
                dto.id(),
                dto.name(),
                dto.species(),
                dto.age(),
                dto.habitat(),
                Instant.now()
        );
        eventPublisher.publishEvent(event);
    }
    @RateLimit(maxCalls = 3, windowSeconds = 60, key = "animal-stats-count")
    @Transactional(readOnly = true)
    public long count() {
        long total = animalRepository.count();
        return Math.max(0L, total);
    }

    private void validateAnimalDto(AnimalDto dto) {
        if (dto == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Дані тварини не можуть бути порожніми");
        }
        if (dto.name() == null || dto.name().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Кличка тварини не може бути порожньою");
        }
        if (dto.species() == null || dto.species().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Вид тварини не може бути порожнім");
        }
        if (dto.age() == null || dto.age() < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Вік тварини не може бути від'ємним");
        }
        if (dto.habitat() == null || dto.habitat().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Середовище проживання не може бути порожнім");
        }
    }
}