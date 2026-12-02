package com.example.anml.port;

import com.example.anml.dto.SpeciesSummaryDto;

public interface SpeciesSummaryLookup {

    SpeciesSummaryDto getSpeciesSummary(String species);
}
