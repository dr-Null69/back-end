Лабораторна робота №8 — Message brokers (RabbitMQ)

1. Брокер повідомлень і Docker Compose (docker-compose.yml)
   - Додано сервіс rabbitmq (rabbitmq:3-management-alpine, порти 5672 і 15672, healthcheck rabbitmq-diagnostics -q ping, том rabbitmq_data).
   - Додано сервіси animal-catalog-service (порт 8080) та animal-dossier-service (порт 8082) із конфігурацією брокера через змінні середовища RABBITMQ_HOST=rabbitmq та RABBITMQ_PORT=5672.
   - У application.yml обох сервісів задано адресу за замовчуванням для запуску з IDE: host=${RABBITMQ_HOST:localhost}, port=${RABBITMQ_PORT:5672}.

2. Спільний контракт подій (common)
   - AnimalEventType — три бізнес-події: ANIMAL_CREATED, ANIMAL_UPDATED, ANIMAL_DELETED.
   - AnimalEventDto — спільний record (eventId, eventType, animalId, name, species, age, habitat, occurredAt) для JSON-серіалізації без залежностей між класами сервісів.

3. Сервіс-публікатор (animal-catalog-service)
   - RabbitProducerConfig — durable TopicExchange (anml.events.exchange, autoDelete=false), routing keys (animal.created, animal.updated, animal.deleted) та JacksonJsonMessageConverter.
   - AnimalService — публікує AnimalEventDto через ApplicationEventPublisher у межах транзакцій create, update, delete.
   - AnimalEventPublisher — обробляє події через @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT) і надсилає повідомлення в RabbitMQ з MessageDeliveryMode.PERSISTENT лише після успішного коміту (при помилці чи rollback події не публікуються).

4. Сервіс-споживач (animal-dossier-service)
   - RabbitConsumerConfig — durable TopicExchange (anml.events.exchange), durable Queue (anml.dossier.events.queue), Binding із шаблоном animal.# та JacksonJsonMessageConverter.
   - AnimalEventConsumer — отримує повідомлення через @RabbitListener(queues = "anml.dossier.events.queue") без прямих HTTP-викликів до animal-catalog-service.
   - AnimalEventLogService — ідемпотентна обробка за унікальним eventId (дублікати ігноруються без зміни стану), журнал подій та підсумки статусів тварин (ACTIVE / UPDATED / ARCHIVED).
   - AnimalEventController — REST-ендпоінти GET /api/events та GET /api/events/animals/{animalId} для перегляду результатів обробки.

5. Тести та перевірка
   - AnimalEventPublishingTest (animal-catalog-service) — перевіряє публікацію 3 подій лише після коміту (AFTER_COMMIT), MessageDeliveryMode.PERSISTENT, відсутність публікації при rollback/помилках, durable exchange та ${RABBITMQ_HOST:localhost}.
   - AnimalEventConsumerIdempotencyTest та AnimalEventControllerWebMvcTest (animal-dossier-service) — перевіряють ідемпотентність повторних eventId, durable exchange/queue/binding, JSON round-trip, ${RABBITMQ_HOST:localhost} та роботу GET /api/events і GET /api/events/animals/{animalId} без AnimalCatalogClient.
   - mvnw verify збирає всі модулі та виконує 71 тест (58 у animal-catalog-service + 13 у animal-dossier-service), а mvnw dependency:tree підтверджує відсутність перехресних залежностей між сервісами.

6. Перевірка в Docker Compose
   - Зібрати JAR перед підняттям контейнерів: ./mvnw.cmd package -DskipTests (або ./mvnw.cmd verify).
   - Запустити стек: docker compose up --build -d (RabbitMQ Management UI: http://localhost:15672, guest/guest).
   - Сценарій із зупиненим споживачем: після першого запуску зупинити docker compose stop animal-dossier-service, виконати дві бізнес-дії у animal-catalog-service (POST/PUT/DELETE /api/animals з авторизацією Keycloak), переконатися в успішних відповідях і повідомленнях у черзі anml.dossier.events.queue, запустити docker compose start animal-dossier-service та перевірити результат через GET http://localhost:8082/api/events.


Лабораторна робота №9 — Interservice communication (HTTP + gRPC)

1. Контракт gRPC та спільні DTO (common)
   - Додано SpeciesSummaryDto та файл animal_catalog.proto (common/src/main/protobuf) з 3 RPC-методами: GetAnimalById, GetAnimalsByHabitat, GetSpeciesSummary.
   - У common/pom.xml підключено protobuf-maven-plugin (io.github.ascopes), який генерує Java-класи та gRPC-стаби у target/generated-sources/protobuf під час збірки (згенеровані файли не комітяться в git).

2. Постачальник даних — REST та gRPC-сервер (animal-catalog-service)
   - InternalCatalogController надає 3 REST-ендпоінти під /api/internal/catalog/** (відкриті в SecurityConfig для міжсервісних запитів).
   - AnimalCatalogGrpcEndpoint + GrpcServerLifecycle (SmartLifecycle) реалізують gRPC-сервер на порту app.grpc.server.port (9090) і повертають Status.NOT_FOUND, якщо ресурс відсутній.
   - Сервер вимкнений за замовчуванням (GRPC_SERVER_ENABLED=false) та активується через app.grpc.server.enabled=true.

3. Порти та адаптери клієнта (animal-dossier-service)
   - Оголошено 3 порти (AnimalProfileLookup, HabitatAnimalsLookup, SpeciesSummaryLookup), з якими працюють AnimalDossierService та CatalogLookupController (/api/catalog-lookup/**).
   - HttpCatalogAdapter — декларативний HTTP-клієнт (AnimalCatalogHttpClient через @HttpExchange / HttpServiceProxyFactory поверх RestClient) із явними connectTimeout і readTimeout.
   - GrpcCatalogAdapter — gRPC-клієнт на ManagedChannel із явним deadline на кожен виклик.

4. Вибір транспорту, тайм-аути й уніфіковані помилки
   - CatalogClientConfig обирає транспорт за app.catalog.transport (http або grpc) та завершує запуск із помилкою (fail-fast), якщо вказано невідоме значення.
   - Адреси й таймаути задаються через конфігурацію (${CATALOG_HTTP_BASE_URL:http://localhost:8080}, ${CATALOG_GRPC_HOST:localhost}, ${CATALOG_GRPC_PORT:9090}, ${CATALOG_HTTP_CONNECT_TIMEOUT:2s}, ${CATALOG_HTTP_READ_TIMEOUT:3s}, ${CATALOG_GRPC_DEADLINE:3s}) і перевизначаються в docker-compose.yml.
   - Усі помилки адаптерів мапляться у CatalogResourceNotFoundException (HTTP 404) або CatalogServiceUnavailableException (HTTP 503) через CatalogClientExceptionHandler — винятки транспортного рівня (RestClientException, StatusRuntimeException) не виходять за межі адаптерів.

5. Тести
   - AnimalCatalogGrpcServerTest — перевірка вимкненого за замовчуванням gRPC-сервера, запуску/зупинки за прапорцем, усіх 3 RPC-методів і gRPC NOT_FOUND.
   - HttpCatalogAdapterTest та GrpcCatalogAdapterTest — перевірка обох адаптерів на локальних серверах, 404/NOT_FOUND, 5xx/INTERNAL, перевищення readTimeout/deadline і відмови з'єднання.
   - CatalogTransportSelectionTest та CatalogLookupControllerWebMvcTest — перевірка перемикання http/grpc, fail-fast на невалідному значенні та HTTP-відповідей 200 / 404 / 503.


Лабораторна робота №10 — Resilience (Resilience4j, Idempotency-Key, ShedLock)

1. Resilience4j поверх портів (animal-dossier-service)
   - Підключено resilience4j-spring-boot4 (2.4.0) і spring-boot-starter-aspectj.
   - Додано декоратори ResilientAnimalProfileLookup, ResilientHabitatAnimalsLookup та ResilientSpeciesSummaryLookup, які огортають CatalogGateway анотаціями @Retry, @CircuitBreaker і @Bulkhead без змін у контролерах і сервісах.
   - Усі числові параметри винесено в application.yml (max-attempts=3, wait-duration=500ms, exponential backoff x2, COUNT_BASED sliding-window-size=6, minimum-number-of-calls=6, failure-rate-threshold=50, wait-duration-in-open-state=10s, permitted-number-of-calls-in-half-open-state=2, bulkhead max-concurrent-calls=2, порядок аспектів CircuitBreaker -> Retry -> Bulkhead).
   - Retry і CircuitBreaker застосовуються лише до CatalogServiceUnavailableException; CatalogResourceNotFoundException і CatalogCallRejectedException ігноруються.
   - Fallback перетворює CallNotPermittedException і BulkheadFullException на CatalogCallRejectedException, який CatalogClientExceptionHandler повертає як HTTP 503 (Call Rejected).
   - ResilienceEventsConfig реєструє RegistryEventConsumer для окремого логування кожної повторної спроби (onRetry) та кожної зміни стану вимикача (onStateTransition).

2. Ключ ідемпотентності (animal-catalog-service)
   - IdempotencyStore (ConcurrentHashMap + атомарний putIfAbsent) і IdempotencyFilter (зареєстрований через IdempotencyConfig після Spring Security з Ordered.LOWEST_PRECEDENCE) перехоплюють POST /api/animals із заголовком Idempotency-Key.
   - Перший запит зберігає відповідь, повторний запит того самого користувача повертає збережену відповідь із заголовком Idempotent-Replay: true без виклику контролера; паралельний повтор у стані IN_PROGRESS повертає 409 Conflict.
   - Ключ прив'язується до користувача (owner:key), відповіді 5xx не зберігаються, запити без Idempotency-Key проходять у звичному режимі.

3. Розподілене блокування ShedLock (animal-catalog-service)
   - Підключено shedlock-spring (7.10.1) і shedlock-provider-jdbc-template (7.10.1); Liquibase-міграція 003-create-shedlock-table.sql створює таблицю shedlock.
   - ShedLockConfig (@EnableScheduling, @EnableSchedulerLock) налаштовує JdbcTemplateLockProvider з usingDbTime().
   - AnimalCatalogAuditScheduler виконує @Scheduled-метод runCatalogAudit(), захищений @SchedulerLock(name = "animalCatalogAudit"), логуючи ідентифікатор інстансу.
   - Перевірка на двох інстансах: запустити два примірники animal-catalog-service на різних портах (--server.port=8080 та --server.port=8083) зі спільною БД PostgreSQL і переконатися, що задача спрацьовує лише на одному інстансі за цикл.

4. Тести та перевірка
   - ResilienceCatalogTest, CatalogLookupControllerWebMvcTest, IdempotencyFilterTest і ShedLockSchedulerTest покривають Retry, CircuitBreaker (CLOSED -> OPEN -> HALF_OPEN -> CLOSED), Bulkhead, fallback 503, усі сценарії Idempotency-Key та блокування ShedLock.
   - mvnw verify виконує 97 тестів (70 у animal-catalog-service + 27 у animal-dossier-service), усі зелені.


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

