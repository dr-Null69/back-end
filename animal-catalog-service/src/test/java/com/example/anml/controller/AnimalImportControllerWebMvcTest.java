package com.example.anml.controller;

import com.example.anml.audit.AnimalRevisionDto;
import com.example.anml.imports.AnimalImportService;
import com.example.anml.imports.ImportLaunchResult;
import com.example.anml.imports.ImportStatusDto;
import com.example.anml.service.AnimalHistoryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration;
import org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.OAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.web.OAuth2ResourceServerWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = {AnimalImportController.class, AnimalHistoryController.class},
        excludeAutoConfiguration = {
                OAuth2ClientAutoConfiguration.class,
                OAuth2ClientWebSecurityAutoConfiguration.class,
                OAuth2ResourceServerAutoConfiguration.class,
                OAuth2ResourceServerWebSecurityAutoConfiguration.class
        }
)
class AnimalImportControllerWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AnimalImportService animalImportService;

    @MockitoBean
    private AnimalHistoryService animalHistoryService;

    @Test
    @WithMockUser(username = "chief_admin", roles = "ADMIN")
    void startImportReturns202WithExecutionId() throws Exception {
        when(animalImportService.start("animals.csv", false))
                .thenReturn(new ImportLaunchResult(15L, "STARTING", "animals.csv"));

        mockMvc.perform(post("/api/admin/imports/animals")
                        .with(csrf())
                        .param("fileName", "animals.csv"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.executionId").value(15))
                .andExpect(jsonPath("$.status").value("STARTING"))
                .andExpect(jsonPath("$.fileName").value("animals.csv"));

        verify(animalImportService).start("animals.csv", false);
    }

    @Test
    @WithMockUser(username = "chief_admin", roles = "ADMIN")
    void forceParameterIsPassedAndConflictIsReturnedAs409() throws Exception {
        when(animalImportService.start("animals.csv", false))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "Файл уже імпортувався"));
        when(animalImportService.start("animals.csv", true))
                .thenReturn(new ImportLaunchResult(16L, "STARTING", "animals.csv"));

        mockMvc.perform(post("/api/admin/imports/animals")
                        .with(csrf())
                        .param("fileName", "animals.csv"))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/admin/imports/animals")
                        .with(csrf())
                        .param("fileName", "animals.csv")
                        .param("force", "true"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.executionId").value(16));
    }

    @Test
    @WithMockUser(username = "chief_admin", roles = "ADMIN")
    void invalidFileNameIsReturnedAs400() throws Exception {
        when(animalImportService.start("../secret.csv", false))
                .thenThrow(new ResponseStatusException(HttpStatus.BAD_REQUEST, "Недопустиме ім'я файлу"));

        mockMvc.perform(post("/api/admin/imports/animals")
                        .with(csrf())
                        .param("fileName", "../secret.csv"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(username = "chief_admin", roles = "ADMIN")
    void statusEndpointReturnsCountersAnd404ForUnknownExecution() throws Exception {
        when(animalImportService.getStatus(15L)).thenReturn(new ImportStatusDto(
                15L, "COMPLETED", "COMPLETED", "animals.csv",
                LocalDateTime.of(2026, 12, 8, 10, 0), LocalDateTime.of(2026, 12, 8, 10, 1),
                6, 3, 1, 3, 1, 2, 0));
        when(animalImportService.getStatus(99L))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "Не знайдено"));

        mockMvc.perform(get("/api/admin/imports/15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.readCount").value(6))
                .andExpect(jsonPath("$.writeCount").value(3))
                .andExpect(jsonPath("$.filterCount").value(1))
                .andExpect(jsonPath("$.skipCount").value(3));

        mockMvc.perform(get("/api/admin/imports/99"))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "chief_admin", roles = "ADMIN")
    void historyEndpointReturnsRevisions() throws Exception {
        when(animalHistoryService.getAnimalHistory(1L)).thenReturn(List.of(
                new AnimalRevisionDto(1, "ADD", "keeper_anna", Instant.parse("2026-12-08T10:00:00Z"),
                        1L, "Сімба", "Лев африканський", 5, "Савана",
                        Instant.parse("2026-12-08T10:00:00Z"), "keeper_anna",
                        Instant.parse("2026-12-08T10:00:00Z"), "keeper_anna")));

        mockMvc.perform(get("/api/admin/animals/1/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].revisionType").value("ADD"))
                .andExpect(jsonPath("$[0].author").value("keeper_anna"))
                .andExpect(jsonPath("$[0].name").value("Сімба"));
    }
}
