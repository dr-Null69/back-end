package com.example.anml.repository;

import com.example.anml.entity.Animal;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AnimalRepository extends JpaRepository<Animal, Long> {

    List<Animal> findByHabitatIgnoreCase(String habitat);

    List<Animal> findBySpeciesIgnoreCase(String species);
}
