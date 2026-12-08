Лабораторна робота №11 — Auditing (Spring Data Auditing, Hibernate Envers, Spring Batch)

1. Spring Data JPA Auditing (animal-catalog-service)
   - Додано JpaAuditingConfig (@EnableJpaAuditing), AuditContext та SecurityAuditorAware, який визначає автора змін із AuditContext або SecurityContextHolder (користувач із JWT/SecurityContext) і повертає fallback "SYSTEM", коли запит виконується без автентифікованого користувача або як anonymousUser.
   - Створено базовий @MappedSuperclass AuditableEntity із полями createdAt, createdBy, updatedAt, updatedBy; успадковано у трьох сутностях — Animal (додано також internalNotes, оновлено AnimalMapper для ігнорування службових/аудитних полів), Enclosure (+ EnclosureRepository) та VeterinaryRecord (+ VeterinaryRecordRepository).

2. Історія змін через Hibernate Envers (animal-catalog-service)
   - Підключено hibernate-envers і ввімкнено spring.jpa.properties.org.hibernate.envers.store_data_at_delete: true.
   - Створено AuditRevisionEntity (@RevisionEntity з полями rev, revtstmp, author) і AuditRevisionListener, що записує автора кожної ревізії через SecurityAuditorAware.
   - Сутності Animal, Enclosure і VeterinaryRecord позначено @Audited; поле Animal.internalNotes позначено @NotAudited як внутрішня службова нотатка, що не потребує збереження повної історії змін.
   - Додано AnimalHistoryService (AuditReaderFactory) та AnimalHistoryController із ендпоїнтом GET /api/admin/animals/{id}/history (доступ лише для ролі ADMIN), який повертає список ревізій (AnimalRevisionDto: номер ревізії, час, тип операції, автор і стан сутності).

3. Chunk-oriented CSV-імпорт у Spring Batch (animal-catalog-service)
   - Підключено spring-boot-starter-batch-jdbc, вимкнено автозапуск задач на старті (spring.batch.job.enabled: false) та ініціалізацію таблиць Spring Batch (spring.batch.jdbc.initialize-schema: never).
   - Налаштування імпорту винесено в application.yml (app.import.directory, chunk-size, skip-limit, batch-identity=BATCH_CSV_IMPORT) через ImportProperties.
   - AnimalImportJobFactory збирає chunk-oriented задачу animalCsvImportJob; AnimalCsvItemProcessor валідує рядки через AnimalDto (@ValidAnimalProfile), створює нові записи, оновлює змінені та повертає null для незмінених (фільтрація без зайвого запису); ImportSkipLogger логує номер пропущеного рядка й причину; ImportPathValidator захищає від path traversal.
   - AnimalImportService запускає імпорт асинхронно під окремою ідентичністю BATCH_CSV_IMPORT через AuditContext.runAs, блокує повторний імпорт того самого файлу зі статусом 409 Conflict (дозволяючи перезапуск за параметром force=true) і повертає 404 для невідомого executionId.
   - AnimalImportController надає ADMIN-ендпоїнти: POST /api/admin/imports/animals?fileName=...&force=false (повертає 202 Accepted і executionId) та GET /api/admin/imports/{executionId} (повертає статус і лічильники readCount, writeCount, filterCount, skipCount).

4. Міграції Liquibase
   - 004-add-auditing-and-entities.sql — додає аудитні стовпці й internal_notes до animals та створює таблиці enclosures і veterinary_records.
   - 005-create-envers-tables.sql — створює revinfo, animals_aud (без internal_notes), enclosures_aud і veterinary_records_aud.
   - 006-create-spring-batch-tables.sql — створює службові таблиці й послідовності Spring Batch 6 для PostgreSQL; усі міграції підключено в db.changelog-master.yaml.

5. Тести та перевірка
   - SecurityAuditorAwareTest, AnimalAuditingIntegrationTest, ImportPathValidatorTest, AnimalCsvImportIntegrationTest та AnimalImportControllerWebMvcTest покривають аудитні поля, fallback "SYSTEM", історію ревізій Envers і @NotAudited, захист від path traversal, chunk-імпорт (додавання/оновлення/пропуск незмінених/skip невалідних/повторний запуск 409 і force=true) та ADMIN-доступи.
   - mvnw verify виконує 117 тестів (90 у animal-catalog-service + 27 у animal-dossier-service), усі зелені.

