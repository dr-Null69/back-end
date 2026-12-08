package com.example.anml.controller;

import com.example.anml.imports.AnimalImportService;
import com.example.anml.imports.ImportLaunchResult;
import com.example.anml.imports.ImportStatusDto;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/imports")
public class AnimalImportController {

    private final AnimalImportService animalImportService;

    public AnimalImportController(AnimalImportService animalImportService) {
        this.animalImportService = animalImportService;
    }

    @PostMapping("/animals")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ImportLaunchResult> startImport(@RequestParam String fileName,
                                                          @RequestParam(defaultValue = "false") boolean force) {
        return ResponseEntity.accepted().body(animalImportService.start(fileName, force));
    }

    @GetMapping("/{executionId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ImportStatusDto getStatus(@PathVariable long executionId) {
        return animalImportService.getStatus(executionId);
    }
}
