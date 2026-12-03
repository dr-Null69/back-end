package com.example.anml.client;

import com.example.anml.controller.CatalogLookupController;
import com.example.anml.dto.AnimalDto;
import com.example.anml.dto.SpeciesSummaryDto;
import com.example.anml.exception.CatalogCallRejectedException;
import com.example.anml.exception.CatalogClientExceptionHandler;
import com.example.anml.exception.CatalogResourceNotFoundException;
import com.example.anml.exception.CatalogServiceUnavailableException;
import com.example.anml.port.AnimalProfileLookup;
import com.example.anml.port.HabitatAnimalsLookup;
import com.example.anml.port.SpeciesSummaryLookup;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = CatalogLookupController.class)
@Import(CatalogClientExceptionHandler.class)
class CatalogLookupControllerWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AnimalProfileLookup animalProfileLookup;

    @MockitoBean
    private HabitatAnimalsLookup habitatAnimalsLookup;

    @MockitoBean
    private SpeciesSummaryLookup speciesSummaryLookup;

    @Test
    void delegatesAllThreeEndpointsToPortsAndReturnsOk() throws Exception {
        when(animalProfileLookup.findById(1L))
                .thenReturn(new AnimalDto(1L, "Leo", "Lion", 5, "Savanna"));
        when(habitatAnimalsLookup.findByHabitat("Savanna"))
                .thenReturn(List.of(new AnimalDto(1L, "Leo", "Lion", 5, "Savanna")));
        when(speciesSummaryLookup.getSpeciesSummary("Lion"))
                .thenReturn(new SpeciesSummaryDto("Lion", 1L, 5.0, 5, 5, List.of("Savanna")));

        mockMvc.perform(get("/api/catalog-lookup/animals/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Leo"))
                .andExpect(jsonPath("$.habitat").value("Savanna"));

        mockMvc.perform(get("/api/catalog-lookup/habitats/Savanna/animals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].species").value("Lion"));

        mockMvc.perform(get("/api/catalog-lookup/species/Lion/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(1))
                .andExpect(jsonPath("$.averageAge").value(5.0));
    }

    @Test
    void translatesNotFoundTo404AndUnavailableTo503() throws Exception {
        when(animalProfileLookup.findById(404L))
                .thenThrow(new CatalogResourceNotFoundException("Тварину з id=404 не знайдено"));
        when(habitatAnimalsLookup.findByHabitat("Savanna"))
                .thenThrow(new CatalogServiceUnavailableException("Сервіс каталогу недоступний"));
        when(speciesSummaryLookup.getSpeciesSummary("Lion"))
                .thenThrow(new CatalogCallRejectedException("Circuit breaker 'catalog' is OPEN for species=Lion"));

        mockMvc.perform(get("/api/catalog-lookup/animals/404"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"));

        mockMvc.perform(get("/api/catalog-lookup/habitats/Savanna/animals"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.error").value("Service Unavailable"));

        mockMvc.perform(get("/api/catalog-lookup/species/Lion/summary"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.error").value("Call Rejected"))
                .andExpect(jsonPath("$.message").value("Circuit breaker 'catalog' is OPEN for species=Lion"));
    }
}
