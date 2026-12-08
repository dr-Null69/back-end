package com.example.anml.imports;

import com.example.anml.dto.AnimalDto;
import com.example.anml.entity.Animal;
import com.example.anml.repository.AnimalRepository;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.batch.infrastructure.item.ItemProcessor;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

public class AnimalCsvItemProcessor implements ItemProcessor<CsvAnimalRow, Animal> {

    private final AnimalRepository animalRepository;
    private final Validator validator;

    public AnimalCsvItemProcessor(AnimalRepository animalRepository, Validator validator) {
        this.animalRepository = animalRepository;
        this.validator = validator;
    }

    @Override
    public Animal process(CsvAnimalRow row) {
        int line = row.lineNumber();
        String name = requireText(line, row.name(), "Кличка тварини не може бути порожньою");
        String species = requireText(line, row.species(), "Вид тварини не може бути порожнім");
        String habitat = requireText(line, row.habitat(), "Середовище проживання не може бути порожнім");
        Integer age = parseAge(line, row.age());

        Set<ConstraintViolation<AnimalDto>> violations = validator.validate(new AnimalDto(null, name, species, age, habitat));
        if (!violations.isEmpty()) {
            String reason = violations.stream()
                    .map(ConstraintViolation::getMessage)
                    .sorted()
                    .collect(Collectors.joining("; "));
            throw new InvalidCsvRowException(line, reason);
        }

        Optional<Animal> existing = animalRepository.findFirstByNameIgnoreCaseAndSpeciesIgnoreCase(name, species);
        if (existing.isPresent()) {
            Animal animal = existing.get();
            if (Objects.equals(animal.getAge(), age) && Objects.equals(animal.getHabitat(), habitat)) {
                return null;
            }
            animal.setAge(age);
            animal.setHabitat(habitat);
            return animal;
        }

        Animal created = new Animal();
        created.setName(name);
        created.setSpecies(species);
        created.setAge(age);
        created.setHabitat(habitat);
        return created;
    }

    private String requireText(int line, String value, String message) {
        if (value == null || value.isBlank()) {
            throw new InvalidCsvRowException(line, message);
        }
        return value.trim();
    }

    private Integer parseAge(int line, String raw) {
        if (raw == null || raw.isBlank()) {
            throw new InvalidCsvRowException(line, "Вік тварини є обов'язковим");
        }
        try {
            return Integer.valueOf(raw.trim());
        } catch (NumberFormatException ex) {
            throw new InvalidCsvRowException(line, "Вік має бути цілим числом, отримано: '" + raw.trim() + "'");
        }
    }
}
