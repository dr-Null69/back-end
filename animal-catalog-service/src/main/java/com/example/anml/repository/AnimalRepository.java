package com.example.anml.repository;

import com.example.anml.entity.Animal;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AnimalRepository extends JpaRepository<Animal, Long> {

    Optional<Animal> findFirstByNameIgnoreCaseAndSpeciesIgnoreCase(String name, String species);

    List<Animal> findByHabitatIgnoreCase(String habitat);

    List<Animal> findBySpeciesIgnoreCase(String species);
}
