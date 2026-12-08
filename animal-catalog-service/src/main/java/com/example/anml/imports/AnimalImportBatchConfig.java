package com.example.anml.imports;

import com.example.anml.repository.AnimalRepository;
import jakarta.validation.Validation;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration
@EnableConfigurationProperties(ImportProperties.class)
public class AnimalImportBatchConfig {

    public static final String IMPORT_TASK_EXECUTOR = "animalImportTaskExecutor";

    @Bean
    public ImportPathValidator importPathValidator(ImportProperties properties) {
        return new ImportPathValidator(properties);
    }

    @Bean
    public ImportSkipLogger importSkipLogger() {
        return new ImportSkipLogger();
    }

    @Bean
    public AnimalCsvItemProcessor animalCsvItemProcessor(AnimalRepository animalRepository) {
        return new AnimalCsvItemProcessor(animalRepository, Validation.buildDefaultValidatorFactory().getValidator());
    }

    @Bean
    public AnimalImportJobFactory animalImportJobFactory(JobRepository jobRepository,
                                                         PlatformTransactionManager transactionManager,
                                                         ImportProperties properties,
                                                         AnimalCsvItemProcessor processor,
                                                         AnimalRepository animalRepository,
                                                         ImportSkipLogger skipLogger) {
        return new AnimalImportJobFactory(jobRepository, transactionManager, properties, processor, animalRepository, skipLogger);
    }

    @Bean(name = IMPORT_TASK_EXECUTOR)
    public ThreadPoolTaskExecutor animalImportTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(10);
        executor.setThreadNamePrefix("animal-import-");
        return executor;
    }

    @Bean
    public AnimalImportService animalImportService(JobRepository jobRepository,
                                                   AnimalImportJobFactory jobFactory,
                                                   ImportPathValidator pathValidator,
                                                   ImportProperties properties,
                                                   @Qualifier(IMPORT_TASK_EXECUTOR) TaskExecutor taskExecutor) {
        return new AnimalImportService(jobRepository, jobFactory, pathValidator, properties, taskExecutor);
    }
}
