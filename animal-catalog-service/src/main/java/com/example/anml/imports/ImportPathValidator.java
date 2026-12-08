package com.example.anml.imports;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Locale;

public class ImportPathValidator {

    private final Path baseDirectory;

    public ImportPathValidator(ImportProperties properties) {
        this.baseDirectory = Path.of(properties.directory()).toAbsolutePath().normalize();
    }

    public Path getBaseDirectory() {
        return baseDirectory;
    }

    public Path resolve(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            throw badRequest("Ім'я файлу імпорту не може бути порожнім");
        }
        String trimmed = fileName.trim();
        if (trimmed.contains("..") || trimmed.contains("/") || trimmed.contains("\\")
                || trimmed.contains(":") || trimmed.indexOf('\0') >= 0) {
            throw badRequest("Недопустиме ім'я файлу імпорту: шляхи та переходи між каталогами заборонені");
        }
        if (!trimmed.toLowerCase(Locale.ROOT).endsWith(".csv")) {
            throw badRequest("Для імпорту дозволені лише файли з розширенням .csv");
        }
        Path resolved;
        try {
            resolved = baseDirectory.resolve(trimmed).normalize();
        } catch (InvalidPathException ex) {
            throw badRequest("Недопустиме ім'я файлу імпорту");
        }
        if (!resolved.startsWith(baseDirectory) || !baseDirectory.equals(resolved.getParent())) {
            throw badRequest("Файл імпорту має знаходитися безпосередньо в каталозі імпорту");
        }
        if (!Files.isRegularFile(resolved)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Файл '" + trimmed + "' не знайдено в каталозі імпорту");
        }
        return resolved;
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
