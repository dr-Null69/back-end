package com.example.anml.client.resilience;

import com.example.anml.client.CatalogGateway;
import com.example.anml.dto.SpeciesSummaryDto;
import com.example.anml.exception.CatalogCallRejectedException;
import com.example.anml.port.SpeciesSummaryLookup;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.bulkhead.annotation.Bulkhead;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;

public class ResilientSpeciesSummaryLookup implements SpeciesSummaryLookup {

    private final CatalogGateway delegate;

    public ResilientSpeciesSummaryLookup(CatalogGateway delegate) {
        this.delegate = delegate;
    }

    @Override
    @Retry(name = "catalog")
    @CircuitBreaker(name = "catalog", fallbackMethod = "circuitOpen")
    @Bulkhead(name = "catalog", fallbackMethod = "tooBusy")
    public SpeciesSummaryDto getSpeciesSummary(String species) {
        return delegate.getSpeciesSummary(species);
    }

    public SpeciesSummaryDto circuitOpen(String species, CallNotPermittedException ex) {
        throw new CatalogCallRejectedException("Circuit breaker 'catalog' is OPEN for species=" + species, ex);
    }

    public SpeciesSummaryDto tooBusy(String species, BulkheadFullException ex) {
        throw new CatalogCallRejectedException("Bulkhead 'catalog' is full for species=" + species, ex);
    }
}
