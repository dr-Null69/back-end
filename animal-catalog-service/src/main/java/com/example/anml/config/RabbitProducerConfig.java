package com.example.anml.config;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitProducerConfig {

    public static final String ANIMAL_EVENTS_EXCHANGE = "anml.events.exchange";
    public static final String ROUTING_KEY_CREATED = "animal.created";
    public static final String ROUTING_KEY_UPDATED = "animal.updated";
    public static final String ROUTING_KEY_DELETED = "animal.deleted";

    @Bean
    public TopicExchange animalEventsExchange() {
        return new TopicExchange(ANIMAL_EVENTS_EXCHANGE, true, false);
    }

    @Bean
    public MessageConverter rabbitMessageConverter() {
        return new JacksonJsonMessageConverter("com.example.anml.event");
    }
}
