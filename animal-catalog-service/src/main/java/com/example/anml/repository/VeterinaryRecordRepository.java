package com.example.anml.repository;

import com.example.anml.entity.VeterinaryRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface VeterinaryRecordRepository extends JpaRepository<VeterinaryRecord, Long> {

    List<VeterinaryRecord> findByAnimalId(Long animalId);
}
