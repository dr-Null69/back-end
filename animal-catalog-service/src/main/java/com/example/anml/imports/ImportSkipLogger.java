package com.example.anml.imports;

import com.example.anml.entity.Animal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.listener.SkipListener;
import org.springframework.batch.infrastructure.item.file.FlatFileParseException;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class ImportSkipLogger implements SkipListener<CsvAnimalRow, Animal> {

    public record SkippedRow(int lineNumber, String stage, String reason) {
    }

    private static final Logger log = LoggerFactory.getLogger(ImportSkipLogger.class);

    private final List<SkippedRow> skippedRows = new CopyOnWriteArrayList<>();

    @Override
    public void onSkipInRead(Throwable t) {
        if (t instanceof FlatFileParseException parseException) {
            Throwable cause = parseException.getCause();
            String reason = cause != null && cause.getMessage() != null ? cause.getMessage() : parseException.getMessage();
            register(parseException.getLineNumber(), "READ", reason + " (вміст: '" + parseException.getInput() + "')");
            return;
        }
        register(-1, "READ", String.valueOf(t.getMessage()));
    }

    @Override
    public void onSkipInProcess(CsvAnimalRow item, Throwable t) {
        if (t instanceof InvalidCsvRowException invalidRow) {
            register(invalidRow.getLineNumber(), "PROCESS", invalidRow.getReason());
            return;
        }
        register(item != null ? item.lineNumber() : -1, "PROCESS", String.valueOf(t.getMessage()));
    }

    @Override
    public void onSkipInWrite(Animal item, Throwable t) {
        register(-1, "WRITE", String.valueOf(t.getMessage()));
    }

    public List<SkippedRow> getSkippedRows() {
        return List.copyOf(skippedRows);
    }

    public void clear() {
        skippedRows.clear();
    }

    private void register(int lineNumber, String stage, String reason) {
        log.warn("Імпорт CSV: рядок {} пропущено на етапі {}: {}", lineNumber, stage, reason);
        skippedRows.add(new SkippedRow(lineNumber, stage, reason));
    }
}
