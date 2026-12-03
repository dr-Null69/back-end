package com.example.anml.client;

import com.example.anml.client.resilience.ResilientAnimalProfileLookup;
import com.example.anml.client.resilience.ResilientHabitatAnimalsLookup;
import com.example.anml.client.resilience.ResilientSpeciesSummaryLookup;
import com.example.anml.config.CatalogClientConfig.CatalogAdapterHolder;
import com.example.anml.config.ResilienceEventsConfig;
import com.example.anml.dto.AnimalDto;
import com.example.anml.dto.SpeciesSummaryDto;
import com.example.anml.exception.CatalogCallRejectedException;
import com.example.anml.exception.CatalogResourceNotFoundException;
import com.example.anml.exception.CatalogServiceUnavailableException;
import com.example.anml.port.AnimalProfileLookup;
import com.example.anml.port.HabitatAnimalsLookup;
import com.example.anml.port.SpeciesSummaryLookup;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.springboot.bulkhead.autoconfigure.BulkheadAutoConfiguration;
import io.github.resilience4j.springboot.circuitbreaker.autoconfigure.CircuitBreakerAutoConfiguration;
import io.github.resilience4j.springboot.retry.autoconfigure.RetryAutoConfiguration;
import io.github.resilience4j.springboot.scheduled.threadpool.autoconfigure.ContextAwareScheduledThreadPoolAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ResilienceCatalogTest {

    @Configuration
    @EnableAspectJAutoProxy
    @Import(ResilienceEventsConfig.class)
    static class TestResilienceConfig {

        @Bean
        CatalogAdapterHolder catalogAdapterHolder() {
            return new CatalogAdapterHolder(mock(CatalogGateway.class));
        }

        @Bean
        AnimalProfileLookup animalProfileLookup(CatalogAdapterHolder holder) {
            return new ResilientAnimalProfileLookup(holder.gateway());
        }

        @Bean
        HabitatAnimalsLookup habitatAnimalsLookup(CatalogAdapterHolder holder) {
            return new ResilientHabitatAnimalsLookup(holder.gateway());
        }

        @Bean
        SpeciesSummaryLookup speciesSummaryLookup(CatalogAdapterHolder holder) {
            return new ResilientSpeciesSummaryLookup(holder.gateway());
        }
    }

    private ApplicationContextRunner baseRunner() {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        ContextAwareScheduledThreadPoolAutoConfiguration.class,
                        CircuitBreakerAutoConfiguration.class,
                        RetryAutoConfiguration.class,
                        BulkheadAutoConfiguration.class
                ))
                .withUserConfiguration(TestResilienceConfig.class)
                .withPropertyValues(
                        "resilience4j.retry.retry-aspect-order=2",
                        "resilience4j.retry.instances.catalog.max-attempts=3",
                        "resilience4j.retry.instances.catalog.wait-duration=10ms",
                        "resilience4j.retry.instances.catalog.enable-exponential-backoff=true",
                        "resilience4j.retry.instances.catalog.exponential-backoff-multiplier=2",
                        "resilience4j.retry.instances.catalog.retry-exceptions=com.example.anml.exception.CatalogServiceUnavailableException",
                        "resilience4j.retry.instances.catalog.ignore-exceptions=com.example.anml.exception.CatalogResourceNotFoundException,com.example.anml.exception.CatalogCallRejectedException",
                        "resilience4j.circuitbreaker.circuit-breaker-aspect-order=1",
                        "resilience4j.circuitbreaker.instances.catalog.sliding-window-type=COUNT_BASED",
                        "resilience4j.circuitbreaker.instances.catalog.sliding-window-size=6",
                        "resilience4j.circuitbreaker.instances.catalog.minimum-number-of-calls=6",
                        "resilience4j.circuitbreaker.instances.catalog.failure-rate-threshold=50",
                        "resilience4j.circuitbreaker.instances.catalog.wait-duration-in-open-state=150ms",
                        "resilience4j.circuitbreaker.instances.catalog.permitted-number-of-calls-in-half-open-state=2",
                        "resilience4j.circuitbreaker.instances.catalog.automatic-transition-from-open-to-half-open-enabled=true",
                        "resilience4j.circuitbreaker.instances.catalog.record-exceptions=com.example.anml.exception.CatalogServiceUnavailableException",
                        "resilience4j.circuitbreaker.instances.catalog.ignore-exceptions=com.example.anml.exception.CatalogResourceNotFoundException,com.example.anml.exception.CatalogCallRejectedException",
                        "resilience4j.bulkhead.bulkhead-aspect-order=3",
                        "resilience4j.bulkhead.instances.catalog.max-concurrent-calls=2",
                        "resilience4j.bulkhead.instances.catalog.max-wait-duration=0ms"
                );
    }

    @Test
    void retryRetriesTransientFailuresAndDoesNotRetryNotFound() {
        baseRunner().run(context -> {
            CatalogGateway gateway = context.getBean(CatalogAdapterHolder.class).gateway();
            AnimalProfileLookup profileLookup = context.getBean(AnimalProfileLookup.class);

            AnimalDto lion = new AnimalDto(1L, "Leo", "Lion", 5, "Savanna");
            when(gateway.findById(1L))
                    .thenThrow(new CatalogServiceUnavailableException("Temporary 1"))
                    .thenThrow(new CatalogServiceUnavailableException("Temporary 2"))
                    .thenReturn(lion);

            AnimalDto result = profileLookup.findById(1L);
            assertEquals("Leo", result.name());
            verify(gateway, times(3)).findById(1L);

            when(gateway.findById(404L))
                    .thenThrow(new CatalogResourceNotFoundException("Not found"));

            assertThrows(CatalogResourceNotFoundException.class, () -> profileLookup.findById(404L));
            verify(gateway, times(1)).findById(404L);
        });
    }

    @Test
    void circuitBreakerIgnoresNotFoundOpensAfterThresholdRejectsCallsAndRecoversThroughHalfOpen() {
        baseRunner().run(context -> {
            CatalogGateway gateway = context.getBean(CatalogAdapterHolder.class).gateway();
            AnimalProfileLookup profileLookup = context.getBean(AnimalProfileLookup.class);
            SpeciesSummaryLookup summaryLookup = context.getBean(SpeciesSummaryLookup.class);
            CircuitBreaker breaker = context.getBean(CircuitBreakerRegistry.class).circuitBreaker("catalog");

            when(gateway.findById(404L))
                    .thenThrow(new CatalogResourceNotFoundException("Not found"));
            for (int i = 0; i < 6; i++) {
                assertThrows(CatalogResourceNotFoundException.class, () -> profileLookup.findById(404L));
            }
            assertEquals(CircuitBreaker.State.CLOSED, breaker.getState());

            when(gateway.findById(500L))
                    .thenThrow(new CatalogServiceUnavailableException("Down"));
            for (int i = 0; i < 6; i++) {
                assertThrows(CatalogServiceUnavailableException.class, () -> profileLookup.findById(500L));
            }
            assertEquals(CircuitBreaker.State.OPEN, breaker.getState());

            assertThrows(CatalogCallRejectedException.class, () -> summaryLookup.getSpeciesSummary("Lion"));
            verify(gateway, never()).getSpeciesSummary("Lion");

            waitUntilHalfOpen(breaker);
            assertEquals(CircuitBreaker.State.HALF_OPEN, breaker.getState());

            SpeciesSummaryDto summary = new SpeciesSummaryDto("Lion", 2L, 5.0, 4, 6, List.of("Savanna"));
            when(gateway.getSpeciesSummary("Lion")).thenReturn(summary);

            assertEquals("Lion", summaryLookup.getSpeciesSummary("Lion").species());
            assertEquals("Lion", summaryLookup.getSpeciesSummary("Lion").species());
            assertEquals(CircuitBreaker.State.CLOSED, breaker.getState());
        });
    }

    @Test
    void bulkheadRejectsThirdConcurrentCallViaFallback() {
        baseRunner()
                .withPropertyValues("resilience4j.retry.instances.catalog.max-attempts=1")
                .run(context -> {
                    CatalogGateway gateway = context.getBean(CatalogAdapterHolder.class).gateway();
                    HabitatAnimalsLookup habitatLookup = context.getBean(HabitatAnimalsLookup.class);

                    CountDownLatch twoEntered = new CountDownLatch(2);
                    CountDownLatch releaseCalls = new CountDownLatch(1);
                    List<AnimalDto> expected = List.of(new AnimalDto(1L, "Leo", "Lion", 5, "Savanna"));

                    when(gateway.findByHabitat("Savanna")).thenAnswer(invocation -> {
                        twoEntered.countDown();
                        releaseCalls.await(5, TimeUnit.SECONDS);
                        return expected;
                    });

                    ExecutorService pool = Executors.newFixedThreadPool(2);
                    try {
                        Future<List<AnimalDto>> first = pool.submit(() -> habitatLookup.findByHabitat("Savanna"));
                        Future<List<AnimalDto>> second = pool.submit(() -> habitatLookup.findByHabitat("Savanna"));

                        assertTrue(twoEntered.await(3, TimeUnit.SECONDS));

                        assertThrows(CatalogCallRejectedException.class, () -> habitatLookup.findByHabitat("Savanna"));

                        releaseCalls.countDown();
                        assertEquals(expected, first.get(3, TimeUnit.SECONDS));
                        assertEquals(expected, second.get(3, TimeUnit.SECONDS));
                    } finally {
                        releaseCalls.countDown();
                        pool.shutdownNow();
                    }
                });
    }

    @Test
    void applicationYamlDefinesAllResilienceNumericParametersInConfiguration() throws IOException {
        String yaml = new ClassPathResource("application.yml").getContentAsString(StandardCharsets.UTF_8);
        assertTrue(yaml.contains("max-attempts: 3"));
        assertTrue(yaml.contains("wait-duration: 500ms"));
        assertTrue(yaml.contains("exponential-backoff-multiplier: 2"));
        assertTrue(yaml.contains("sliding-window-size: 6"));
        assertTrue(yaml.contains("minimum-number-of-calls: 6"));
        assertTrue(yaml.contains("failure-rate-threshold: 50"));
        assertTrue(yaml.contains("wait-duration-in-open-state: 10s"));
        assertTrue(yaml.contains("permitted-number-of-calls-in-half-open-state: 2"));
        assertTrue(yaml.contains("max-concurrent-calls: 2"));
        assertTrue(yaml.contains("CatalogServiceUnavailableException"));
        assertTrue(yaml.contains("CatalogResourceNotFoundException"));
        assertTrue(yaml.contains("CatalogCallRejectedException"));
    }

    private void waitUntilHalfOpen(CircuitBreaker breaker) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 2000;
        while (breaker.getState() != CircuitBreaker.State.HALF_OPEN && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
    }
}
