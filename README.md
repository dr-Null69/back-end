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

