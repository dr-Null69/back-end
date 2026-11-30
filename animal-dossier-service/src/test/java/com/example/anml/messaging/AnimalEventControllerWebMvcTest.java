package com.example.anml.messaging;

import com.example.anml.controller.AnimalEventController;
import com.example.anml.event.AnimalEventDto;
import com.example.anml.event.AnimalEventType;
import com.example.anml.service.AnimalEventLogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AnimalEventController.class)
@Import({AnimalEventLogService.class, AnimalEventConsumer.class})
class AnimalEventControllerWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AnimalEventConsumer animalEventConsumer;

    @Autowired
    private AnimalEventLogService animalEventLogService;

    @BeforeEach
    void setUp() {
        animalEventLogService.clear();
    }

    @Test
    void consumedEventsAreExposedThroughEventEndpointsWithoutDuplicateInflation() throws Exception {
        AnimalEventDto created = new AnimalEventDto(
                "web-evt-1", AnimalEventType.ANIMAL_CREATED, 42L, "Zara", "Zebra", 4, "Plains",
                Instant.parse("2026-03-01T08:00:00Z")
        );
        AnimalEventDto updated = new AnimalEventDto(
                "web-evt-2", AnimalEventType.ANIMAL_UPDATED, 42L, "Zara Updated", "Plains Zebra", 5, "Park",
                Instant.parse("2026-03-01T08:05:00Z")
        );
        AnimalEventDto deleted = new AnimalEventDto(
                "web-evt-3", AnimalEventType.ANIMAL_DELETED, 42L, null, null, null, null,
                Instant.parse("2026-03-01T08:10:00Z")
        );

        animalEventConsumer.onAnimalEvent(created);
        animalEventConsumer.onAnimalEvent(created);
        animalEventConsumer.onAnimalEvent(updated);
        animalEventConsumer.onAnimalEvent(deleted);

        mockMvc.perform(get("/api/events"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalEvents").value(3))
                .andExpect(jsonPath("$.events.length()").value(3))
                .andExpect(jsonPath("$.events[0].eventType").value("ANIMAL_CREATED"))
                .andExpect(jsonPath("$.events[1].eventType").value("ANIMAL_UPDATED"))
                .andExpect(jsonPath("$.events[2].eventType").value("ANIMAL_DELETED"))
                .andExpect(jsonPath("$.animalStatuses.length()").value(1))
                .andExpect(jsonPath("$.animalStatuses[0].status").value("ARCHIVED"))
                .andExpect(jsonPath("$.animalStatuses[0].processedEventsCount").value(3));

        mockMvc.perform(get("/api/events/animals/42"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.animalId").value(42))
                .andExpect(jsonPath("$.summary.name").value("Zara Updated"))
                .andExpect(jsonPath("$.summary.species").value("Plains Zebra"))
                .andExpect(jsonPath("$.summary.habitat").value("Park"))
                .andExpect(jsonPath("$.summary.status").value("ARCHIVED"))
                .andExpect(jsonPath("$.summary.lastEventType").value("ANIMAL_DELETED"))
                .andExpect(jsonPath("$.summary.processedEventsCount").value(3))
                .andExpect(jsonPath("$.events.length()").value(3));
    }

    @Test
    void unknownAnimalReturnsNotFound() throws Exception {
        mockMvc.perform(get("/api/events/animals/999"))
                .andExpect(status().isNotFound());
    }
}
