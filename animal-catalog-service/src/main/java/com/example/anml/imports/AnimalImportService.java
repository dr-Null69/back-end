package com.example.anml.imports;

import com.example.anml.audit.AuditContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.ExitStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.JobInstance;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Path;

public class AnimalImportService {

    public static final String PARAM_FILE_NAME = "fileName";
    public static final String PARAM_FORCE_RUN = "forceRun";

    private static final Logger log = LoggerFactory.getLogger(AnimalImportService.class);

    private final JobRepository jobRepository;
    private final AnimalImportJobFactory jobFactory;
    private final ImportPathValidator pathValidator;
    private final ImportProperties properties;
    private final TaskExecutor taskExecutor;

    public AnimalImportService(JobRepository jobRepository,
                               AnimalImportJobFactory jobFactory,
                               ImportPathValidator pathValidator,
                               ImportProperties properties,
                               TaskExecutor taskExecutor) {
        this.jobRepository = jobRepository;
        this.jobFactory = jobFactory;
        this.pathValidator = pathValidator;
        this.properties = properties;
        this.taskExecutor = taskExecutor;
    }

    public ImportLaunchResult start(String fileName, boolean force) {
        Path file = pathValidator.resolve(fileName);
        String normalizedName = file.getFileName().toString();

        JobParameters baseParameters = new JobParametersBuilder()
                .addString(PARAM_FILE_NAME, normalizedName)
                .toJobParameters();

        JobInstance existingInstance = jobRepository.getJobInstance(AnimalImportJobFactory.JOB_NAME, baseParameters);
        if (existingInstance != null) {
            JobExecution lastExecution = jobRepository.getLastJobExecution(existingInstance);
            if (lastExecution != null && lastExecution.isRunning()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Імпорт файлу '" + normalizedName + "' ще виконується (executionId=" + lastExecution.getId() + ")");
            }
            if (!force) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Файл '" + normalizedName + "' уже імпортувався. Для свідомого повторного запуску використайте force=true");
            }
        }

        JobParameters parameters = existingInstance == null
                ? baseParameters
                : new JobParametersBuilder(baseParameters)
                .addLong(PARAM_FORCE_RUN, System.currentTimeMillis())
                .toJobParameters();

        Job job = jobFactory.createJob(file);
        JobInstance instance = jobRepository.getJobInstance(AnimalImportJobFactory.JOB_NAME, parameters);
        if (instance == null) {
            instance = jobRepository.createJobInstance(AnimalImportJobFactory.JOB_NAME, parameters);
        }
        JobExecution execution = jobRepository.createJobExecution(instance, parameters, new ExecutionContext());

        try {
            taskExecutor.execute(() -> AuditContext.runAs(properties.batchIdentity(), () -> runJob(job, execution)));
        } catch (TaskRejectedException ex) {
            markFailed(execution, ex);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Черга імпорту переповнена, спробуйте пізніше");
        }

        return new ImportLaunchResult(execution.getId(), BatchStatus.STARTING.name(), normalizedName);
    }

    public ImportStatusDto getStatus(long executionId) {
        JobExecution execution;
        try {
            execution = jobRepository.getJobExecution(executionId);
        } catch (EmptyResultDataAccessException ex) {
            execution = null;
        }
        if (execution == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Виконання імпорту з executionId=" + executionId + " не знайдено");
        }

        long readCount = 0;
        long writeCount = 0;
        long filterCount = 0;
        long readSkipCount = 0;
        long processSkipCount = 0;
        long writeSkipCount = 0;
        for (StepExecution step : execution.getStepExecutions()) {
            readCount += step.getReadCount();
            writeCount += step.getWriteCount();
            filterCount += step.getFilterCount();
            readSkipCount += step.getReadSkipCount();
            processSkipCount += step.getProcessSkipCount();
            writeSkipCount += step.getWriteSkipCount();
        }

        return new ImportStatusDto(
                execution.getId(),
                execution.getStatus().name(),
                execution.getExitStatus() != null ? execution.getExitStatus().getExitCode() : null,
                execution.getJobParameters().getString(PARAM_FILE_NAME),
                execution.getStartTime(),
                execution.getEndTime(),
                readCount,
                writeCount,
                filterCount,
                readSkipCount + processSkipCount + writeSkipCount,
                readSkipCount,
                processSkipCount,
                writeSkipCount
        );
    }

    private void runJob(Job job, JobExecution execution) {
        try {
            job.execute(execution);
        } catch (Exception ex) {
            log.error("Імпорт CSV (executionId={}) завершився помилкою", execution.getId(), ex);
            markFailed(execution, ex);
        }
    }

    private void markFailed(JobExecution execution, Exception ex) {
        execution.setStatus(BatchStatus.FAILED);
        execution.setExitStatus(ExitStatus.FAILED.addExitDescription(ex));
        jobRepository.update(execution);
    }
}
