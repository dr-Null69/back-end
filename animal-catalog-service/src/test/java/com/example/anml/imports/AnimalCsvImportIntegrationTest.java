package com.example.anml.imports;

import com.example.anml.audit.AnimalRevisionDto;
import com.example.anml.audit.AuditBatchTestConfig;
import com.example.anml.entity.Animal;
import com.example.anml.repository.AnimalRepository;
import com.example.anml.service.AnimalHistoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

@SpringBootTest(classes = AuditBatchTestConfig.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:importdb;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.batch.job.enabled=false",
        "spring.batch.jdbc.initialize-schema=never",
        "app.import.directory=target/test-classes/imports",
        "app.import.chunk-size=2",
        "app.import.skip-limit=3",
        "app.import.batch-identity=BATCH_CSV_IMPORT"
})
class AnimalCsvImportIntegrationTest {

    private static final Set<String> RUNNING_STATUSES = Set.of("STARTING", "STARTED", "STOPPING");

    @Autowired
    private AnimalImportService importService;

    @Autowired
    private AnimalRepository animalRepository;

    @Autowired
    private AnimalHistoryService historyService;

    @Autowired
    private ImportSkipLogger skipLogger;

    @BeforeEach
    void setUp() {
        skipLogger.clear();
    }

    @Test
    void importCreatesUpdatesFiltersAndSkipsRowsUnderBatchIdentity() {
        ImportLaunchResult launch = importService.start("animals-mixed.csv", false);
        assertEquals("STARTING", launch.status());
        assertEquals("animals-mixed.csv", launch.fileName());

        ImportStatusDto status = awaitFinished(launch.executionId());

        assertEquals("COMPLETED", status.status());
        assertEquals(6, status.readCount());
        assertEquals(3, status.writeCount());
        assertEquals(1, status.filterCount());
        assertEquals(1, status.readSkipCount());
        assertEquals(2, status.processSkipCount());
        assertEquals(3, status.skipCount());

        List<ImportSkipLogger.SkippedRow> skipped = skipLogger.getSkippedRows();
        assertEquals(Set.of(5, 6, 7), skipped.stream().map(ImportSkipLogger.SkippedRow::lineNumber).collect(java.util.stream.Collectors.toSet()));
        assertTrue(skipped.stream().anyMatch(row -> row.lineNumber() == 5 && row.reason().contains("abc")));
        assertTrue(skipped.stream().anyMatch(row -> row.lineNumber() == 6 && row.reason().contains("Кличка")));
        assertTrue(skipped.stream().anyMatch(row -> row.lineNumber() == 7 && row.stage().equals("READ")));

        Animal nala = animalRepository.findFirstByNameIgnoreCaseAndSpeciesIgnoreCase("Нала", "Лев африканський").orElseThrow();
        assertEquals("BATCH_CSV_IMPORT", nala.getCreatedBy());
        assertEquals("BATCH_CSV_IMPORT", nala.getUpdatedBy());

        Animal skipper = animalRepository.findFirstByNameIgnoreCaseAndSpeciesIgnoreCase("Шкіпер", "Пінгвін імператорський").orElseThrow();
        assertEquals(4, skipper.getAge());
        assertEquals("SYSTEM", skipper.getCreatedBy());
        assertEquals("BATCH_CSV_IMPORT", skipper.getUpdatedBy());

        Animal simba = animalRepository.findFirstByNameIgnoreCaseAndSpeciesIgnoreCase("Сімба", "Лев африканський").orElseThrow();
        assertEquals("SYSTEM", simba.getUpdatedBy());

        assertTrue(animalRepository.findFirstByNameIgnoreCaseAndSpeciesIgnoreCase("Мілка", "Корова").isPresent());
        assertTrue(animalRepository.findFirstByNameIgnoreCaseAndSpeciesIgnoreCase("Зебра", "Зебра").isEmpty());

        List<AnimalRevisionDto> nalaHistory = historyService.getAnimalHistory(nala.getId());
        assertEquals("ADD", nalaHistory.get(0).revisionType());
        assertEquals("BATCH_CSV_IMPORT", nalaHistory.get(0).author());

        List<AnimalRevisionDto> skipperHistory = historyService.getAnimalHistory(skipper.getId());
        assertEquals("MOD", skipperHistory.get(0).revisionType());
        assertEquals("BATCH_CSV_IMPORT", skipperHistory.get(0).author());
    }

    @Test
    void repeatedImportIsRejectedWithConflictUnlessForced() {
        ImportLaunchResult first = importService.start("animals-duplicate.csv", false);
        ImportStatusDto firstStatus = awaitFinished(first.executionId());
        assertEquals("COMPLETED", firstStatus.status());
        assertEquals(1, firstStatus.writeCount());

        ResponseStatusException conflict = assertThrows(ResponseStatusException.class,
                () -> importService.start("animals-duplicate.csv", false));
        assertEquals(409, conflict.getStatusCode().value());

        ImportLaunchResult forced = importService.start("animals-duplicate.csv", true);
        assertNotEquals(first.executionId(), forced.executionId());
        ImportStatusDto forcedStatus = awaitFinished(forced.executionId());
        assertEquals("COMPLETED", forcedStatus.status());
        assertEquals(0, forcedStatus.writeCount());
        assertEquals(1, forcedStatus.filterCount());
    }

    @Test
    void importFailsWhenSkipLimitIsExceeded() {
        ImportLaunchResult launch = importService.start("animals-too-many-errors.csv", false);

        ImportStatusDto status = awaitFinished(launch.executionId());

        assertEquals("FAILED", status.status());
        assertEquals(0, status.writeCount());
    }

    @Test
    void rejectsPathTraversalMissingFilesAndUnknownExecutions() {
        ResponseStatusException traversal = assertThrows(ResponseStatusException.class,
                () -> importService.start("../application.yml", false));
        assertEquals(400, traversal.getStatusCode().value());

        ResponseStatusException missing = assertThrows(ResponseStatusException.class,
                () -> importService.start("missing.csv", false));
        assertEquals(404, missing.getStatusCode().value());

        ResponseStatusException unknownExecution = assertThrows(ResponseStatusException.class,
                () -> importService.getStatus(987654L));
        assertEquals(404, unknownExecution.getStatusCode().value());
    }

    private ImportStatusDto awaitFinished(long executionId) {
        long deadline = System.currentTimeMillis() + 30_000;
        while (System.currentTimeMillis() < deadline) {
            ImportStatusDto status = importService.getStatus(executionId);
            assertNotNull(status);
            if (!RUNNING_STATUSES.contains(status.status())) {
                return status;
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                fail("Очікування завершення імпорту було перервано");
            }
        }
        return fail("Імпорт не завершився за 30 секунд");
    }
}
