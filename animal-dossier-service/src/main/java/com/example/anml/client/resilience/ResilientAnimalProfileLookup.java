package com.example.anml.client.resilience;

import com.example.anml.client.CatalogGateway;
import com.example.anml.dto.AnimalDto;
import com.example.anml.exception.CatalogCallRejectedException;
import com.example.anml.port.AnimalProfileLookup;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.bulkhead.annotation.Bulkhead;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;

public class ResilientAnimalProfileLookup implements AnimalProfileLookup {

    private final CatalogGateway delegate;

    public ResilientAnimalProfileLookup(CatalogGateway delegate) {
        this.delegate = delegate;
    }

    @Override
    @Retry(name = "catalog")
    @CircuitBreaker(name = "catalog", fallbackMethod = "circuitOpen")
    @Bulkhead(name = "catalog", fallbackMethod = "tooBusy")
    public AnimalDto findById(Long animalId) {
        return delegate.findById(animalId);
    }

    public AnimalDto circuitOpen(Long animalId, CallNotPermittedException ex) {
        throw new CatalogCallRejectedException("Circuit breaker 'catalog' is OPEN for animalId=" + animalId, ex);
    }

    public AnimalDto tooBusy(Long animalId, BulkheadFullException ex) {
        throw new CatalogCallRejectedException("Bulkhead 'catalog' is full for animalId=" + animalId, ex);
    }
}
