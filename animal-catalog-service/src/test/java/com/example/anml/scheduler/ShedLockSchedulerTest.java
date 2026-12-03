package com.example.anml.scheduler;

import com.example.anml.config.ShedLockConfig;
import com.example.anml.repository.AnimalRepository;
import net.javacrumbs.shedlock.core.DefaultLockingTaskExecutor;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.ClassPathResource;
import org.springframework.scheduling.annotation.Scheduled;

import javax.sql.DataSource;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ShedLockSchedulerTest {

    @Test
    void liquibaseMasterIncludesShedLockTableAndYamlDefinesSchedulerProperties() throws IOException {
        String masterYaml = new ClassPathResource("db/changelog/db.changelog-master.yaml")
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(masterYaml.contains("003-create-shedlock-table.sql"));

        String migrationSql = new ClassPathResource("db/changelog/003-create-shedlock-table.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(migrationSql.contains("CREATE TABLE shedlock"));
        assertTrue(migrationSql.contains("lock_until"));
        assertTrue(migrationSql.contains("locked_at"));
        assertTrue(migrationSql.contains("locked_by"));
        assertTrue(migrationSql.contains("PRIMARY KEY (name)"));

        String appYaml = new ClassPathResource("application.yml").getContentAsString(StandardCharsets.UTF_8);
        assertTrue(appYaml.contains("audit-interval-ms:"));
        assertTrue(appYaml.contains("audit-lock-at-most-for:"));
        assertTrue(appYaml.contains("audit-lock-at-least-for:"));
    }

    @Test
    void auditSchedulerHasScheduledAndSchedulerLockAnnotationsAndCountsAnimals() throws NoSuchMethodException {
        Method method = AnimalCatalogAuditScheduler.class.getMethod("runCatalogAudit");
        Scheduled scheduled = method.getAnnotation(Scheduled.class);
        SchedulerLock schedulerLock = method.getAnnotation(SchedulerLock.class);

        assertNotNull(scheduled);
        assertTrue(scheduled.fixedRateString().contains("app.scheduler.audit-interval-ms"));
        assertNotNull(schedulerLock);
        assertEquals("animalCatalogAudit", schedulerLock.name());

        AnimalRepository repository = mock(AnimalRepository.class);
        when(repository.count()).thenReturn(7L);
        AnimalCatalogAuditScheduler scheduler = new AnimalCatalogAuditScheduler(repository);

        scheduler.runCatalogAudit();
        verify(repository).count();
    }

    @Test
    @SuppressWarnings("unchecked")
    void shedLockConfigCreatesJdbcTemplateLockProviderWhenDataSourcePresent() {
        DataSource dataSource = mock(DataSource.class);
        ObjectProvider<DataSource> presentProvider = mock(ObjectProvider.class);
        when(presentProvider.getIfAvailable()).thenReturn(dataSource);

        LockProvider provider = new ShedLockConfig().lockProvider(presentProvider);
        assertInstanceOf(JdbcTemplateLockProvider.class, provider);
    }

    @Test
    void twoInstancesCompetingForSharedLockExecuteScheduledTaskOnlyOnce() throws Exception {
        AtomicBoolean held = new AtomicBoolean(false);
        LockProvider sharedLockProvider = lockConfiguration -> {
            if (held.compareAndSet(false, true)) {
                return Optional.of(() -> held.set(false));
            }
            return Optional.empty();
        };

        DefaultLockingTaskExecutor instance1Executor = new DefaultLockingTaskExecutor(sharedLockProvider);
        DefaultLockingTaskExecutor instance2Executor = new DefaultLockingTaskExecutor(sharedLockProvider);
        LockConfiguration lockConfig = new LockConfiguration(
                Instant.now(),
                "animalCatalogAudit",
                Duration.ofSeconds(30),
                Duration.ofSeconds(5)
        );

        AtomicInteger executions = new AtomicInteger();
        CountDownLatch firstEntered = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);

        ExecutorService instances = Executors.newFixedThreadPool(2);
        try {
            Future<?> firstRun = instances.submit(() -> instance1Executor.executeWithLock((Runnable) () -> {
                executions.incrementAndGet();
                firstEntered.countDown();
                try {
                    assertTrue(releaseFirst.await(5, TimeUnit.SECONDS));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }, lockConfig));

            assertTrue(firstEntered.await(3, TimeUnit.SECONDS));

            Future<?> secondRun = instances.submit(() -> instance2Executor.executeWithLock((Runnable) () ->
                    executions.incrementAndGet(), lockConfig));

            secondRun.get(3, TimeUnit.SECONDS);
            assertEquals(1, executions.get());

            releaseFirst.countDown();
            firstRun.get(3, TimeUnit.SECONDS);
            assertEquals(1, executions.get());
        } finally {
            releaseFirst.countDown();
            instances.shutdownNow();
        }
    }
}
