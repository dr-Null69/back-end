package com.example.anml.port;

import com.example.anml.dto.AnimalDto;

public interface AnimalProfileLookup {

    AnimalDto findById(Long animalId);
}
