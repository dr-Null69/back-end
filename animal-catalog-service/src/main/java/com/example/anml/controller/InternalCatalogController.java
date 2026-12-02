package com.example.anml.controller;

import com.example.anml.dto.AnimalDto;
import com.example.anml.dto.SpeciesSummaryDto;
import com.example.anml.service.AnimalService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/internal/catalog")
public class InternalCatalogController {

    private final AnimalService animalService;

    public InternalCatalogController(AnimalService animalService) {
        this.animalService = animalService;
    }

    @GetMapping("/animals/{id}")
    public AnimalDto getAnimalById(@PathVariable Long id) {
        return animalService.findById(id);
    }

    @GetMapping("/habitats/{habitat}/animals")
    public List<AnimalDto> getAnimalsByHabitat(@PathVariable String habitat) {
        return animalService.findByHabitat(habitat);
    }

    @GetMapping("/species/{species}/summary")
    public SpeciesSummaryDto getSpeciesSummary(@PathVariable String species) {
        return animalService.getSpeciesSummary(species);
    }
}
