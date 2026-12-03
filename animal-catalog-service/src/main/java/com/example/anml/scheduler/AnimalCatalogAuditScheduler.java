package com.example.anml.scheduler;

import com.example.anml.repository.AnimalRepository;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.lang.management.ManagementFactory;

@Component
public class AnimalCatalogAuditScheduler {

    private static final Logger log = LoggerFactory.getLogger(AnimalCatalogAuditScheduler.class);

    private final AnimalRepository animalRepository;

    public AnimalCatalogAuditScheduler(AnimalRepository animalRepository) {
        this.animalRepository = animalRepository;
    }

    @Scheduled(fixedRateString = "${app.scheduler.audit-interval-ms:10000}")
    @SchedulerLock(
            name = "animalCatalogAudit",
            lockAtMostFor = "${app.scheduler.audit-lock-at-most-for:PT30S}",
            lockAtLeastFor = "${app.scheduler.audit-lock-at-least-for:PT5S}"
    )
    public void runCatalogAudit() {
        long totalAnimals = animalRepository.count();
        String instanceId = ManagementFactory.getRuntimeMXBean().getName();
        log.info("CATALOG AUDIT виконано інстансом {}: всього тварин у каталозі = {}", instanceId, totalAnimals);
    }
}
