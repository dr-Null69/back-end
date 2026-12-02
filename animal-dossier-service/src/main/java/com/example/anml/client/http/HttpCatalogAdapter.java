package com.example.anml.client.http;

import com.example.anml.client.CatalogGateway;
import com.example.anml.dto.AnimalDto;
import com.example.anml.dto.SpeciesSummaryDto;
import com.example.anml.exception.CatalogResourceNotFoundException;
import com.example.anml.exception.CatalogServiceUnavailableException;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.function.Supplier;

public class HttpCatalogAdapter implements CatalogGateway {

    private final AnimalCatalogHttpClient httpClient;

    public HttpCatalogAdapter(AnimalCatalogHttpClient httpClient) {
        this.httpClient = httpClient;
    }

    @Override
    public AnimalDto findById(Long animalId) {
        return execute(
                () -> httpClient.getAnimalById(animalId),
                "Тварину з id=" + animalId + " не знайдено в каталозі",
                "HTTP-запит профілю тварини id=" + animalId
        );
    }

    @Override
    public List<AnimalDto> findByHabitat(String habitat) {
        return execute(
                () -> httpClient.getAnimalsByHabitat(habitat),
                "Тварин у середовищі '" + habitat + "' не знайдено в каталозі",
                "HTTP-запит тварин для середовища '" + habitat + "'"
        );
    }

    @Override
    public SpeciesSummaryDto getSpeciesSummary(String species) {
        return execute(
                () -> httpClient.getSpeciesSummary(species),
                "Зведення для виду '" + species + "' не знайдено в каталозі",
                "HTTP-запит статистики виду '" + species + "'"
        );
    }

    private <T> T execute(Supplier<T> call, String notFoundMessage, String operationDescription) {
        try {
            return call.get();
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                throw new CatalogResourceNotFoundException(notFoundMessage, ex);
            }
            throw new CatalogServiceUnavailableException(
                    operationDescription + " завершився помилкою HTTP " + ex.getStatusCode().value(),
                    ex
            );
        } catch (RestClientException ex) {
            throw new CatalogServiceUnavailableException(
                    operationDescription + " не виконано: сервіс каталогу недоступний або перевищено тайм-аут",
                    ex
            );
        }
    }
}
