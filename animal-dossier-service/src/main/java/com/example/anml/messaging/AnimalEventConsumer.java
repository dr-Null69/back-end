package com.example.anml.messaging;

import com.example.anml.config.RabbitConsumerConfig;
import com.example.anml.event.AnimalEventDto;
import com.example.anml.service.AnimalEventLogService;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class AnimalEventConsumer {

    private final AnimalEventLogService animalEventLogService;

    public AnimalEventConsumer(AnimalEventLogService animalEventLogService) {
        this.animalEventLogService = animalEventLogService;
    }

    @RabbitListener(queues = RabbitConsumerConfig.ANIMAL_EVENTS_QUEUE)
    public void onAnimalEvent(AnimalEventDto event) {
        animalEventLogService.processEvent(event);
    }
}
