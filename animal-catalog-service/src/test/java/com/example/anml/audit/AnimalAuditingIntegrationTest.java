package com.example.anml.audit;

import com.example.anml.entity.Animal;
import com.example.anml.entity.Enclosure;
import com.example.anml.entity.VeterinaryRecord;
import com.example.anml.repository.AnimalRepository;
import com.example.anml.repository.EnclosureRepository;
import com.example.anml.repository.VeterinaryRecordRepository;
import com.example.anml.service.AnimalHistoryService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.envers.AuditReaderFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(classes = AuditBatchTestConfig.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:auditingdb;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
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
class AnimalAuditingIntegrationTest {

    @Autowired
    private AnimalRepository animalRepository;

    @Autowired
    private EnclosureRepository enclosureRepository;

    @Autowired
    private VeterinaryRecordRepository veterinaryRecordRepository;

    @Autowired
    private AnimalHistoryService animalHistoryService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @PersistenceContext
    private EntityManager entityManager;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void auditFieldsUseCurrentUserOnCreateAndUpdate() {
        authenticate("keeper_anna");
        Animal saved = animalRepository.save(new Animal(null, "Аудит1", "Лев африканський", 3, "Савана"));

        assertEquals("keeper_anna", saved.getCreatedBy());
        assertEquals("keeper_anna", saved.getUpdatedBy());
        assertNotNull(saved.getCreatedAt());
        assertNotNull(saved.getUpdatedAt());

        authenticate("admin_bob");
        saved.setAge(4);
        Animal updated = animalRepository.save(saved);

        assertEquals("keeper_anna", updated.getCreatedBy());
        assertEquals("admin_bob", updated.getUpdatedBy());
        assertFalse(updated.getUpdatedAt().isBefore(updated.getCreatedAt()));
    }

    @Test
    void fallsBackToSystemWhenNoAuthenticatedUserOrAnonymous() {
        Animal withoutUser = animalRepository.save(new Animal(null, "Аудит2", "Лев африканський", 3, "Савана"));
        assertEquals("SYSTEM", withoutUser.getCreatedBy());
        assertEquals("SYSTEM", withoutUser.getUpdatedBy());

        SecurityContextHolder.getContext().setAuthentication(
                new AnonymousAuthenticationToken("key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
        Animal anonymous = animalRepository.save(new Animal(null, "Аудит3", "Лев африканський", 3, "Савана"));
        assertEquals("SYSTEM", anonymous.getCreatedBy());
    }

    @Test
    void enclosureAndVeterinaryRecordAreAuditedToo() {
        authenticate("vet_olga");
        Enclosure enclosure = enclosureRepository.save(new Enclosure(null, "Вольєр А", "Зона 1", 4));
        Animal animal = animalRepository.save(new Animal(null, "Аудит4", "Лев африканський", 5, "Савана"));
        VeterinaryRecord record = veterinaryRecordRepository.save(
                new VeterinaryRecord(null, animal.getId(), "Здоровий", "Олена", Instant.now()));

        assertEquals("vet_olga", enclosure.getCreatedBy());
        assertNotNull(enclosure.getCreatedAt());
        assertEquals("vet_olga", record.getCreatedBy());
        assertEquals("vet_olga", record.getUpdatedBy());
        assertNotNull(record.getUpdatedAt());
    }

    @Test
    void enversStoresRevisionsWithAuthorAndSkipsNotAuditedField() {
        authenticate("keeper_anna");
        Animal animal = new Animal(null, "Аудит5", "Лев африканський", 3, "Савана");
        animal.setInternalNotes("secret");
        Animal created = animalRepository.save(animal);
        Long id = created.getId();

        authenticate("admin_bob");
        created.setAge(4);
        animalRepository.save(created);

        assertEquals("secret", animalRepository.findById(id).orElseThrow().getInternalNotes());

        authenticate("chief");
        animalRepository.deleteById(id);

        List<AnimalRevisionDto> history = animalHistoryService.getAnimalHistory(id);

        assertEquals(3, history.size());
        assertEquals(List.of("ADD", "MOD", "DEL"), history.stream().map(AnimalRevisionDto::revisionType).toList());
        assertEquals(List.of("keeper_anna", "admin_bob", "chief"), history.stream().map(AnimalRevisionDto::author).toList());
        assertEquals(3, history.get(0).age());
        assertEquals(4, history.get(1).age());
        assertEquals(history.stream().map(AnimalRevisionDto::revisionNumber).sorted().toList(),
                history.stream().map(AnimalRevisionDto::revisionNumber).toList());
        assertNotNull(history.get(0).revisionTimestamp());

        int firstRevision = history.get(0).revisionNumber();
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            Animal historic = AuditReaderFactory.get(entityManager).find(Animal.class, id, firstRevision);
            assertNotNull(historic);
            assertNull(historic.getInternalNotes());
        });
    }

    @Test
    void historyRejectsInvalidAndUnknownIds() {
        ResponseStatusException invalid = assertThrows(ResponseStatusException.class,
                () -> animalHistoryService.getAnimalHistory(0L));
        assertEquals(400, invalid.getStatusCode().value());

        ResponseStatusException unknown = assertThrows(ResponseStatusException.class,
                () -> animalHistoryService.getAnimalHistory(987654L));
        assertEquals(404, unknown.getStatusCode().value());
    }

    private void authenticate(String username) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(username, "n/a", AuthorityUtils.createAuthorityList("ROLE_USER")));
    }
}
