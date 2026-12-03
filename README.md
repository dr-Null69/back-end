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
