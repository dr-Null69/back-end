package com.example.anml.port;

import com.example.anml.dto.AnimalDto;

import java.util.List;

public interface HabitatAnimalsLookup {

    List<AnimalDto> findByHabitat(String habitat);
}
