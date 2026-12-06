package com.example.anml.service;

import com.example.anml.audit.AnimalRevisionDto;
import com.example.anml.audit.AuditRevisionEntity;
import com.example.anml.entity.Animal;
import jakarta.persistence.EntityManager;
import org.hibernate.envers.AuditReaderFactory;
import org.hibernate.envers.RevisionType;
import org.hibernate.envers.query.AuditEntity;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class AnimalHistoryService {

    private final EntityManager entityManager;

    public AnimalHistoryService(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    public List<AnimalRevisionDto> getAnimalHistory(Long animalId) {
        if (animalId == null || animalId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ID тварини має бути додатним числом");
        }
        List<Object[]> rows = AuditReaderFactory.get(entityManager)
                .createQuery()
                .forRevisionsOfEntity(Animal.class, false, true)
                .add(AuditEntity.id().eq(animalId))
                .addOrder(AuditEntity.revisionNumber().asc())
                .getResultList();

        if (rows == null || rows.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Історію змін для тварини з id=" + animalId + " не знайдено"
            );
        }

        return rows.stream()
                .map(this::toRevisionDto)
                .toList();
    }

    private AnimalRevisionDto toRevisionDto(Object[] row) {
        Animal entity = (Animal) row[0];
        AuditRevisionEntity revision = (AuditRevisionEntity) row[1];
        RevisionType revisionType = (RevisionType) row[2];
        return new AnimalRevisionDto(
                revision.getRev(),
                revisionType.name(),
                revision.getAuthor(),
                revision.getRevisionInstant(),
                entity.getId(),
                entity.getName(),
                entity.getSpecies(),
                entity.getAge(),
                entity.getHabitat(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy()
        );
    }
}
