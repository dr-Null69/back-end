package com.example.anml.messaging;

import com.example.anml.config.RabbitProducerConfig;
import com.example.anml.dto.AnimalDto;
import com.example.anml.entity.Animal;
import com.example.anml.event.AnimalEventDto;
import com.example.anml.event.AnimalEventType;
import com.example.anml.mapper.AnimalMapper;
import com.example.anml.repository.AnimalRepository;
import com.example.anml.service.AnimalService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringJUnitConfig(classes = AnimalEventPublishingTest.TestTxConfig.class)
class AnimalEventPublishingTest {

    @Configuration
    @EnableTransactionManagement
    @Import({AnimalService.class, AnimalEventPublisher.class, RabbitProducerConfig.class})
    static class TestTxConfig {

        @Bean
        PlatformTransactionManager transactionManager() {
            return new InMemoryTransactionManager();
        }
    }

    static class InMemoryTransactionManager extends AbstractPlatformTransactionManager {

        private static final ThreadLocal<Boolean> ACTIVE = new ThreadLocal<>();
        private static final ThreadLocal<Boolean> ROLLBACK_ONLY = new ThreadLocal<>();

        private static class TxObject {
            private boolean active;
        }

        @Override
        protected Object doGetTransaction() {
            TxObject tx = new TxObject();
            tx.active = Boolean.TRUE.equals(ACTIVE.get());
            return tx;
        }

        @Override
        protected boolean isExistingTransaction(Object transaction) {
            return ((TxObject) transaction).active;
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            ((TxObject) transaction).active = true;
            ACTIVE.set(Boolean.TRUE);
            ROLLBACK_ONLY.set(Boolean.FALSE);
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
        }

        @Override
        protected void doSetRollbackOnly(DefaultTransactionStatus status) {
            ROLLBACK_ONLY.set(Boolean.TRUE);
        }

        @Override
        protected void doCleanupAfterCompletion(Object transaction) {
            ACTIVE.remove();
            ROLLBACK_ONLY.remove();
        }
    }

    @Autowired
    private AnimalService animalService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private TopicExchange animalEventsExchange;

    @Autowired
    private MessageConverter rabbitMessageConverter;

    @MockitoBean
    private AnimalRepository animalRepository;

    @MockitoBean
    private AnimalMapper animalMapper;

    @MockitoBean
    private RabbitTemplate rabbitTemplate;

    @Test
    void createUpdateDeletePublishEventsOnlyAfterCommit() {
        AnimalDto createInput = new AnimalDto(null, "Leo", "Lion", 5, "Savanna");
        Animal createEntity = buildAnimal(1L, "Leo", "Lion", 5, "Savanna");
        AnimalDto createdDto = new AnimalDto(1L, "Leo", "Lion", 5, "Savanna");

        when(animalMapper.toEntity(createInput)).thenReturn(createEntity);
        when(animalRepository.save(createEntity)).thenAnswer(invocation -> {
            verifyNoInteractions(rabbitTemplate);
            return createEntity;
        });
        when(animalMapper.toDto(createEntity)).thenReturn(createdDto);

        AnimalDto result = animalService.create(createInput);
        assertEquals(createdDto, result);

        AnimalEventDto createdEvent = verifyAndCapturePublishedEvent(RabbitProducerConfig.ROUTING_KEY_CREATED);
        assertDoesNotThrow(() -> UUID.fromString(createdEvent.eventId()));
        assertEquals(AnimalEventType.ANIMAL_CREATED, createdEvent.eventType());
        assertEquals(1L, createdEvent.animalId());
        assertEquals("Leo", createdEvent.name());
        assertEquals("Lion", createdEvent.species());
        assertEquals(5, createdEvent.age());
        assertEquals("Savanna", createdEvent.habitat());
        assertNotNull(createdEvent.occurredAt());

        clearInvocations(rabbitTemplate);

        AnimalDto updateInput = new AnimalDto(1L, "Leo Updated", "African Lion", 6, "Reserve");
        Animal existingEntity = buildAnimal(1L, "Leo", "Lion", 5, "Savanna");
        Animal updatedEntity = buildAnimal(1L, "Leo Updated", "African Lion", 6, "Reserve");
        AnimalDto updatedDto = new AnimalDto(1L, "Leo Updated", "African Lion", 6, "Reserve");

        when(animalRepository.findById(1L)).thenReturn(Optional.of(existingEntity));
        when(animalRepository.save(existingEntity)).thenAnswer(invocation -> {
            verifyNoInteractions(rabbitTemplate);
            return updatedEntity;
        });
        when(animalMapper.toDto(updatedEntity)).thenReturn(updatedDto);

        AnimalDto updatedResult = animalService.update(1L, updateInput);
        assertEquals(updatedDto, updatedResult);

        AnimalEventDto updatedEvent = verifyAndCapturePublishedEvent(RabbitProducerConfig.ROUTING_KEY_UPDATED);
        assertEquals(AnimalEventType.ANIMAL_UPDATED, updatedEvent.eventType());
        assertEquals(1L, updatedEvent.animalId());
        assertEquals("Leo Updated", updatedEvent.name());
        assertEquals("African Lion", updatedEvent.species());
        assertEquals(6, updatedEvent.age());
        assertEquals("Reserve", updatedEvent.habitat());

        clearInvocations(rabbitTemplate);

        when(animalRepository.findById(1L)).thenReturn(Optional.of(updatedEntity));
        when(animalRepository.existsById(1L)).thenReturn(true);
        doAnswer(invocation -> {
            verifyNoInteractions(rabbitTemplate);
            return null;
        }).when(animalRepository).deleteById(1L);

        animalService.delete(1L);

        AnimalEventDto deletedEvent = verifyAndCapturePublishedEvent(RabbitProducerConfig.ROUTING_KEY_DELETED);
        assertEquals(AnimalEventType.ANIMAL_DELETED, deletedEvent.eventType());
        assertEquals(1L, deletedEvent.animalId());
    }

    @Test
    void rolledBackTransactionAndInvalidActionsPublishNoEvents() {
        AnimalDto createInput = new AnimalDto(null, "Milo", "Tiger", 4, "Jungle");
        Animal entity = buildAnimal(2L, "Milo", "Tiger", 4, "Jungle");
        AnimalDto savedDto = new AnimalDto(2L, "Milo", "Tiger", 4, "Jungle");

        when(animalMapper.toEntity(createInput)).thenReturn(entity);
        when(animalRepository.save(entity)).thenReturn(entity);
        when(animalMapper.toDto(entity)).thenReturn(savedDto);

        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.executeWithoutResult(status -> {
            animalService.create(createInput);
            status.setRollbackOnly();
        });

        verifyNoInteractions(rabbitTemplate);

        AnimalDto invalidDto = new AnimalDto(null, " ", "Tiger", 4, "Jungle");
        assertThrows(ResponseStatusException.class, () -> animalService.create(invalidDto));
        verifyNoInteractions(rabbitTemplate);

        when(animalRepository.findById(99L)).thenReturn(Optional.empty());
        assertThrows(ResponseStatusException.class, () -> animalService.update(99L, createInput));
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void rabbitProducerConfigUsesDurableExchangePersistentConverterAndEnvHost() throws IOException {
        assertEquals(RabbitProducerConfig.ANIMAL_EVENTS_EXCHANGE, animalEventsExchange.getName());
        assertTrue(animalEventsExchange.isDurable());
        assertFalse(animalEventsExchange.isAutoDelete());
        assertInstanceOf(JacksonJsonMessageConverter.class, rabbitMessageConverter);

        String yaml = new ClassPathResource("application.yml").getContentAsString(StandardCharsets.UTF_8);
        assertTrue(yaml.contains("host: ${RABBITMQ_HOST:localhost}"));
    }

    private AnimalEventDto verifyAndCapturePublishedEvent(String expectedRoutingKey) {
        ArgumentCaptor<AnimalEventDto> eventCaptor = ArgumentCaptor.forClass(AnimalEventDto.class);
        ArgumentCaptor<MessagePostProcessor> postProcessorCaptor = ArgumentCaptor.forClass(MessagePostProcessor.class);

        verify(rabbitTemplate).convertAndSend(
                eq(RabbitProducerConfig.ANIMAL_EVENTS_EXCHANGE),
                eq(expectedRoutingKey),
                eventCaptor.capture(),
                postProcessorCaptor.capture()
        );

        Message probeMessage = new Message(new byte[0], new MessageProperties());
        Message processed = postProcessorCaptor.getValue().postProcessMessage(probeMessage);
        assertEquals(MessageDeliveryMode.PERSISTENT, processed.getMessageProperties().getDeliveryMode());

        return eventCaptor.getValue();
    }

    private Animal buildAnimal(Long id, String name, String species, Integer age, String habitat) {
        Animal animal = new Animal();
        animal.setId(id);
        animal.setName(name);
        animal.setSpecies(species);
        animal.setAge(age);
        animal.setHabitat(habitat);
        return animal;
    }
}
