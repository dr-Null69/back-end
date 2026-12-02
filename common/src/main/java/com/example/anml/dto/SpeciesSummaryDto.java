package com.example.anml.dto;

import java.util.List;

public record SpeciesSummaryDto(
        String species,
        long totalCount,
        double averageAge,
        int minAge,
        int maxAge,
        List<String> habitats
) {
}
