package com.example.anml.imports;

import com.example.anml.entity.Animal;
import com.example.anml.repository.AnimalRepository;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.batch.infrastructure.item.file.FlatFileItemReader;
import org.springframework.batch.infrastructure.item.file.LineMapper;
import org.springframework.batch.infrastructure.item.file.builder.FlatFileItemReaderBuilder;
import org.springframework.batch.infrastructure.item.file.transform.DelimitedLineTokenizer;
import org.springframework.batch.infrastructure.item.file.transform.FieldSet;
import org.springframework.batch.infrastructure.item.file.FlatFileParseException;
import org.springframework.core.io.FileSystemResource;
import org.springframework.transaction.PlatformTransactionManager;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

public class AnimalImportJobFactory {

    public static final String JOB_NAME = "animalCsvImportJob";
    public static final String STEP_NAME = "animalCsvImportStep";

    private final JobRepository jobRepository;
    private final PlatformTransactionManager transactionManager;
    private final ImportProperties properties;
    private final AnimalCsvItemProcessor processor;
    private final AnimalRepository animalRepository;
    private final ImportSkipLogger skipLogger;

    public AnimalImportJobFactory(JobRepository jobRepository,
                                  PlatformTransactionManager transactionManager,
                                  ImportProperties properties,
                                  AnimalCsvItemProcessor processor,
                                  AnimalRepository animalRepository,
                                  ImportSkipLogger skipLogger) {
        this.jobRepository = jobRepository;
        this.transactionManager = transactionManager;
        this.properties = properties;
        this.processor = processor;
        this.animalRepository = animalRepository;
        this.skipLogger = skipLogger;
    }

    public Job createJob(Path file) {
        ItemWriter<Animal> writer = chunk -> animalRepository.saveAll(chunk.getItems());

        Step step = new StepBuilder(STEP_NAME, jobRepository)
                .<CsvAnimalRow, Animal>chunk(properties.chunkSize(), transactionManager)
                .reader(createReader(file))
                .processor(processor)
                .writer(writer)
                .faultTolerant()
                .skipLimit(properties.skipLimit())
                .skip(FlatFileParseException.class)
                .skip(InvalidCsvRowException.class)
                .listener(skipLogger)
                .build();

        return new JobBuilder(JOB_NAME, jobRepository)
                .start(step)
                .build();
    }

    private FlatFileItemReader<CsvAnimalRow> createReader(Path file) {
        DelimitedLineTokenizer tokenizer = new DelimitedLineTokenizer();
        tokenizer.setNames("name", "species", "age", "habitat");
        tokenizer.setStrict(true);

        LineMapper<CsvAnimalRow> lineMapper = (line, lineNumber) -> {
            FieldSet fieldSet = tokenizer.tokenize(line);
            return new CsvAnimalRow(
                    lineNumber,
                    fieldSet.readString("name"),
                    fieldSet.readString("species"),
                    fieldSet.readString("age"),
                    fieldSet.readString("habitat")
            );
        };

        return new FlatFileItemReaderBuilder<CsvAnimalRow>()
                .name("animalCsvReader")
                .resource(new FileSystemResource(file))
                .encoding(StandardCharsets.UTF_8.name())
                .linesToSkip(1)
                .lineMapper(lineMapper)
                .build();
    }
}
