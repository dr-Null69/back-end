package com.example.anml.messaging;

import com.example.anml.config.RabbitConsumerConfig;
import com.example.anml.event.AnimalEventDto;
import com.example.anml.event.AnimalEventType;
import com.example.anml.service.AnimalEventLogService;
import com.example.anml.service.AnimalEventLogService.AnimalActivitySummary;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnimalEventConsumerIdempotencyTest {

    @Test
    void duplicateEventIdsAreIgnoredWithoutAlteringLogOrSummary() {
        AnimalEventLogService logService = new AnimalEventLogService();
        AnimalEventConsumer consumer = new AnimalEventConsumer(logService);

        Instant t1 = Instant.parse("2026-01-01T10:00:00Z");
        Instant t2 = Instant.parse("2026-01-01T10:05:00Z");
        Instant t3 = Instant.parse("2026-01-01T10:10:00Z");

        AnimalEventDto created = new AnimalEventDto(
                "evt-1", AnimalEventType.ANIMAL_CREATED, 10L, "Simba", "Lion", 3, "Savanna", t1
        );
        AnimalEventDto updated = new AnimalEventDto(
                "evt-2", AnimalEventType.ANIMAL_UPDATED, 10L, "Simba II", "African Lion", 4, "Reserve", t2
        );
        AnimalEventDto deleted = new AnimalEventDto(
                "evt-3", AnimalEventType.ANIMAL_DELETED, 10L, null, null, null, null, t3
        );

        assertTrue(logService.processEvent(created));
        assertFalse(logService.processEvent(created));
        consumer.onAnimalEvent(created);

        assertEquals(1, logService.getAllEvents().size());
        AnimalActivitySummary afterCreate = logService.getAnimalSummary(10L).orElseThrow();
        assertEquals("ACTIVE", afterCreate.status());
        assertEquals(AnimalEventType.ANIMAL_CREATED, afterCreate.lastEventType());
        assertEquals(1, afterCreate.processedEventsCount());

        assertTrue(logService.processEvent(updated));
        consumer.onAnimalEvent(updated);

        assertEquals(2, logService.getAllEvents().size());
        AnimalActivitySummary afterUpdate = logService.getAnimalSummary(10L).orElseThrow();
        assertEquals("UPDATED", afterUpdate.status());
        assertEquals("Simba II", afterUpdate.name());
        assertEquals("African Lion", afterUpdate.species());
        assertEquals("Reserve", afterUpdate.habitat());
        assertEquals(AnimalEventType.ANIMAL_UPDATED, afterUpdate.lastEventType());
        assertEquals(2, afterUpdate.processedEventsCount());

        consumer.onAnimalEvent(deleted);
        consumer.onAnimalEvent(deleted);
        assertFalse(logService.processEvent(created));

        assertEquals(3, logService.getAllEvents().size());
        assertEquals(3, logService.getEventsForAnimal(10L).size());

        Optional<AnimalActivitySummary> afterDeleteOpt = logService.getAnimalSummary(10L);
        assertTrue(afterDeleteOpt.isPresent());
        AnimalActivitySummary afterDelete = afterDeleteOpt.get();
        assertEquals("ARCHIVED", afterDelete.status());
        assertEquals("Simba II", afterDelete.name());
        assertEquals("African Lion", afterDelete.species());
        assertEquals("Reserve", afterDelete.habitat());
        assertEquals(AnimalEventType.ANIMAL_DELETED, afterDelete.lastEventType());
        assertEquals(3, afterDelete.processedEventsCount());
        assertEquals(t3, afterDelete.lastUpdatedAt());
    }

    @Test
    void consumerConfigDeclaresDurableTopologyJsonRoundTripAndEnvHost() throws IOException {
        RabbitConsumerConfig config = new RabbitConsumerConfig();

        TopicExchange exchange = config.animalEventsExchange();
        assertEquals(RabbitConsumerConfig.ANIMAL_EVENTS_EXCHANGE, exchange.getName());
        assertTrue(exchange.isDurable());
        assertFalse(exchange.isAutoDelete());

        Queue queue = config.animalEventsQueue();
        assertEquals(RabbitConsumerConfig.ANIMAL_EVENTS_QUEUE, queue.getName());
        assertTrue(queue.isDurable());
        assertFalse(queue.isAutoDelete());
        assertFalse(queue.isExclusive());

        Binding binding = config.animalEventsBinding(queue, exchange);
        assertEquals(RabbitConsumerConfig.ANIMAL_EVENTS_ROUTING_PATTERN, binding.getRoutingKey());
        assertEquals(RabbitConsumerConfig.ANIMAL_EVENTS_EXCHANGE, binding.getExchange());
        assertEquals(RabbitConsumerConfig.ANIMAL_EVENTS_QUEUE, binding.getDestination());
        assertEquals(Binding.DestinationType.QUEUE, binding.getDestinationType());

        MessageConverter converter = config.rabbitMessageConverter();
        assertInstanceOf(JacksonJsonMessageConverter.class, converter);

        AnimalEventDto original = new AnimalEventDto(
                "evt-json", AnimalEventType.ANIMAL_CREATED, 77L, "Nala", "Lion", 2, "Savanna",
                Instant.parse("2026-02-01T12:00:00Z")
        );
        Message message = converter.toMessage(original, new MessageProperties());
        Object decoded = converter.fromMessage(message);
        assertEquals(original, decoded);

        String yaml = new ClassPathResource("application.yml").getContentAsString(StandardCharsets.UTF_8);
        assertTrue(yaml.contains("host: ${RABBITMQ_HOST:localhost}"));
    }
}
