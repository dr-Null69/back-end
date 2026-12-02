package com.example.anml.client;

import com.example.anml.port.AnimalProfileLookup;
import com.example.anml.port.HabitatAnimalsLookup;
import com.example.anml.port.SpeciesSummaryLookup;

public interface CatalogGateway extends AnimalProfileLookup, HabitatAnimalsLookup, SpeciesSummaryLookup {
}
