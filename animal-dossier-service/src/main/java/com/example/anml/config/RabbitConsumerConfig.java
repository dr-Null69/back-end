package com.example.anml.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConsumerConfig {

    public static final String ANIMAL_EVENTS_EXCHANGE = "anml.events.exchange";
    public static final String ANIMAL_EVENTS_QUEUE = "anml.dossier.events.queue";
    public static final String ANIMAL_EVENTS_ROUTING_PATTERN = "animal.#";

    @Bean
    public TopicExchange animalEventsExchange() {
        return new TopicExchange(ANIMAL_EVENTS_EXCHANGE, true, false);
    }

    @Bean
    public Queue animalEventsQueue() {
        return QueueBuilder.durable(ANIMAL_EVENTS_QUEUE).build();
    }

    @Bean
    public Binding animalEventsBinding(Queue animalEventsQueue, TopicExchange animalEventsExchange) {
        return BindingBuilder.bind(animalEventsQueue)
                .to(animalEventsExchange)
                .with(ANIMAL_EVENTS_ROUTING_PATTERN);
    }

    @Bean
    public MessageConverter rabbitMessageConverter() {
        return new JacksonJsonMessageConverter("com.example.anml.event");
    }
}
