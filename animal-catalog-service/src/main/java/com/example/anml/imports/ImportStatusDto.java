package com.example.anml.imports;

import java.time.LocalDateTime;

public record ImportStatusDto(
        long executionId,
        String status,
        String exitCode,
        String fileName,
        LocalDateTime startTime,
        LocalDateTime endTime,
        long readCount,
        long writeCount,
        long filterCount,
        long skipCount,
        long readSkipCount,
        long processSkipCount,
        long writeSkipCount
) {
}
