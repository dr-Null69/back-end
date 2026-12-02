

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

