package com.example.anml.controller;

import com.example.anml.audit.AnimalRevisionDto;
import com.example.anml.service.AnimalHistoryService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin/animals")
public class AnimalHistoryController {

    private final AnimalHistoryService animalHistoryService;

    public AnimalHistoryController(AnimalHistoryService animalHistoryService) {
        this.animalHistoryService = animalHistoryService;
    }

    @GetMapping("/{id}/history")
    @PreAuthorize("hasRole('ADMIN')")
    public List<AnimalRevisionDto> getAnimalHistory(@PathVariable Long id) {
        return animalHistoryService.getAnimalHistory(id);
    }
}
