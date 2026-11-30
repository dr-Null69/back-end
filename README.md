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

