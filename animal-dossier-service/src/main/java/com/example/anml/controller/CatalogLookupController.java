package com.example.anml.controller;

import com.example.anml.dto.AnimalDto;
import com.example.anml.dto.SpeciesSummaryDto;
import com.example.anml.port.AnimalProfileLookup;
import com.example.anml.port.HabitatAnimalsLookup;
import com.example.anml.port.SpeciesSummaryLookup;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/catalog-lookup")
public class CatalogLookupController {

    private final AnimalProfileLookup animalProfileLookup;
    private final HabitatAnimalsLookup habitatAnimalsLookup;
    private final SpeciesSummaryLookup speciesSummaryLookup;

    public CatalogLookupController(AnimalProfileLookup animalProfileLookup,
                                   HabitatAnimalsLookup habitatAnimalsLookup,
                                   SpeciesSummaryLookup speciesSummaryLookup) {
        this.animalProfileLookup = animalProfileLookup;
        this.habitatAnimalsLookup = habitatAnimalsLookup;
        this.speciesSummaryLookup = speciesSummaryLookup;
    }

    @GetMapping("/animals/{id}")
    public AnimalDto findAnimalById(@PathVariable Long id) {
        return animalProfileLookup.findById(id);
    }

    @GetMapping("/habitats/{habitat}/animals")
    public List<AnimalDto> findAnimalsByHabitat(@PathVariable String habitat) {
        return habitatAnimalsLookup.findByHabitat(habitat);
    }

    @GetMapping("/species/{species}/summary")
    public SpeciesSummaryDto getSpeciesSummary(@PathVariable String species) {
        return speciesSummaryLookup.getSpeciesSummary(species);
    }
}
