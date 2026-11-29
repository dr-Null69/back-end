package com.example.anml.messaging;

import com.example.anml.config.RabbitProducerConfig;
import com.example.anml.event.AnimalEventDto;
import com.example.anml.event.AnimalEventType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class AnimalEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(AnimalEventPublisher.class);

    private final RabbitTemplate rabbitTemplate;

    public AnimalEventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publishAfterCommit(AnimalEventDto event) {
        String routingKey = resolveRoutingKey(event.eventType());
        rabbitTemplate.convertAndSend(
                RabbitProducerConfig.ANIMAL_EVENTS_EXCHANGE,
                routingKey,
                event,
                message -> {
                    message.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
                    return message;
                }
        );
        log.info("Опубліковано подію {} (eventId={}, animalId={}) у exchange '{}' із routingKey '{}'",
                event.eventType(), event.eventId(), event.animalId(),
                RabbitProducerConfig.ANIMAL_EVENTS_EXCHANGE, routingKey);
    }

    private String resolveRoutingKey(AnimalEventType eventType) {
        return switch (eventType) {
            case ANIMAL_CREATED -> RabbitProducerConfig.ROUTING_KEY_CREATED;
            case ANIMAL_UPDATED -> RabbitProducerConfig.ROUTING_KEY_UPDATED;
            case ANIMAL_DELETED -> RabbitProducerConfig.ROUTING_KEY_DELETED;
        };
    }
}
