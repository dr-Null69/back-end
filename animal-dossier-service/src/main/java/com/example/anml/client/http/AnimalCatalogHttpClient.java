package com.example.anml.client.http;

import com.example.anml.dto.AnimalDto;
import com.example.anml.dto.SpeciesSummaryDto;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

import java.util.List;

@HttpExchange("/api/internal/catalog")
public interface AnimalCatalogHttpClient {

    @GetExchange("/animals/{id}")
    AnimalDto getAnimalById(@PathVariable("id") Long id);

    @GetExchange("/habitats/{habitat}/animals")
    List<AnimalDto> getAnimalsByHabitat(@PathVariable("habitat") String habitat);

    @GetExchange("/species/{species}/summary")
    SpeciesSummaryDto getSpeciesSummary(@PathVariable("species") String species);
}
