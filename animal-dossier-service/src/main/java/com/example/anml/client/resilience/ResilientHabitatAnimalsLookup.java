package com.example.anml.client.resilience;

import com.example.anml.client.CatalogGateway;
import com.example.anml.dto.AnimalDto;
import com.example.anml.exception.CatalogCallRejectedException;
import com.example.anml.port.HabitatAnimalsLookup;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.bulkhead.annotation.Bulkhead;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;

import java.util.List;

public class ResilientHabitatAnimalsLookup implements HabitatAnimalsLookup {

    private final CatalogGateway delegate;

    public ResilientHabitatAnimalsLookup(CatalogGateway delegate) {
        this.delegate = delegate;
    }

    @Override
    @Retry(name = "catalog")
    @CircuitBreaker(name = "catalog", fallbackMethod = "circuitOpen")
    @Bulkhead(name = "catalog", fallbackMethod = "tooBusy")
    public List<AnimalDto> findByHabitat(String habitat) {
        return delegate.findByHabitat(habitat);
    }

    public List<AnimalDto> circuitOpen(String habitat, CallNotPermittedException ex) {
        throw new CatalogCallRejectedException("Circuit breaker 'catalog' is OPEN for habitat=" + habitat, ex);
    }

    public List<AnimalDto> tooBusy(String habitat, BulkheadFullException ex) {
        throw new CatalogCallRejectedException("Bulkhead 'catalog' is full for habitat=" + habitat, ex);
    }
}
