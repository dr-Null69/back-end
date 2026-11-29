package com.example.anml.controller;

import com.example.anml.event.AnimalEventDto;
import com.example.anml.service.AnimalEventLogService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/events")
public class AnimalEventController {

    private final AnimalEventLogService animalEventLogService;

    public AnimalEventController(AnimalEventLogService animalEventLogService) {
        this.animalEventLogService = animalEventLogService;
    }

    @GetMapping
    public Map<String, Object> getAllEvents() {
        List<AnimalEventDto> events = animalEventLogService.getAllEvents();
        return Map.of(
                "totalEvents", events.size(),
                "events", events,
                "animalStatuses", animalEventLogService.getAllSummaries()
        );
    }

    @GetMapping("/animals/{animalId}")
    public Map<String, Object> getAnimalEvents(@PathVariable Long animalId) {
        AnimalEventLogService.AnimalActivitySummary summary = animalEventLogService.getAnimalSummary(animalId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Подій для тварини з id=" + animalId + " не знайдено"));
        return Map.of(
                "summary", summary,
                "events", animalEventLogService.getEventsForAnimal(animalId)
        );
    }
}
