package com.example.anml.imports;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ImportPathValidatorTest {

    @TempDir
    Path tempDir;

    private ImportPathValidator validator;

    @BeforeEach
    void setUp() throws IOException {
        Files.writeString(tempDir.resolve("animals.csv"), "name,species,age,habitat\n");
        Files.createDirectories(tempDir.resolve("nested"));
        Files.writeString(tempDir.resolve("nested").resolve("hidden.csv"), "name,species,age,habitat\n");
        validator = new ImportValidatorFactory().create(tempDir);
    }

    @Test
    void resolvesExistingCsvInsideBaseDirectory() {
        Path resolved = validator.resolve("animals.csv");

        assertEquals(tempDir.toAbsolutePath().normalize().resolve("animals.csv"), resolved);
    }

    @Test
    void rejectsPathTraversalAbsolutePathsSubdirectoriesAndWrongExtension() {
        String[] invalidNames = {
                "../secret.csv",
                "..\\secret.csv",
                "nested/hidden.csv",
                "nested\\hidden.csv",
                "/etc/passwd.csv",
                "C:\\Windows\\animals.csv",
                "animals.txt",
                "..",
                "",
                "   "
        };

        for (String invalidName : invalidNames) {
            ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> validator.resolve(invalidName),
                    "Очікувалась відмова для: '" + invalidName + "'");
            assertEquals(400, ex.getStatusCode().value(), "Невірний статус для: '" + invalidName + "'");
        }
        ResponseStatusException nullName = assertThrows(ResponseStatusException.class, () -> validator.resolve(null));
        assertEquals(400, nullName.getStatusCode().value());
    }

    @Test
    void returnsNotFoundForMissingFile() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> validator.resolve("missing.csv"));

        assertEquals(404, ex.getStatusCode().value());
    }

    private static final class ImportValidatorFactory {

        ImportPathValidator create(Path directory) {
            return new ImportPathValidator(new ImportProperties(directory.toString(), 10, 5, "BATCH_CSV_IMPORT"));
        }
    }
}
