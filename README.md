# Referral & Friends Service

Автономный REST backend на Java 17 без Spring Boot и других комплексных серверных фреймворков. Используются JDK `HttpServer`, JDBC, PostgreSQL и Jackson.

## Требования

- JDK 17+
- Maven 3.8+
- Docker и Docker Compose (для быстрого запуска PostgreSQL) либо установленный PostgreSQL 14+
- Интернет при первой сборке Maven (для загрузки зависимостей)

## Быстрый запуск PostgreSQL через Docker Compose

Из корня проекта выполните:

```bash
docker compose up -d postgres
```

Контейнер создаёт БД `referrals`, пользователя `referrals` и пароль `referrals`. Данные сохраняются в Docker volume `referrals_pgdata`.

Для интеграционных тестов один раз создайте отдельную базу:

```bash
docker exec referral-friends-postgres createdb -U referrals referrals_test
```

## Запуск приложения

```bash
mvn clean test
mvn exec:java
```

По умолчанию приложение подключается к `jdbc:postgresql://localhost:5432/referrals` с пользователем и паролем `referrals`.
Параметры можно переопределить переменными окружения:

- `PORT` — порт HTTP-сервера (по умолчанию `8080`);
- `DB_URL` — JDBC URL PostgreSQL;
- `DB_USER` — пользователь БД;
- `DB_PASSWORD` — пароль БД.

Пример подключения к другой БД:

```bash
DB_URL=jdbc:postgresql://localhost:5432/my_referrals DB_USER=my_user DB_PASSWORD=my_password mvn exec:java
```

Проверка доступности:

```bash
curl http://localhost:8080/health
```

## Структура проекта

```text
src/main/java/com/example/referrals/Main.java  # HTTP-сервер, маршрутизация, бизнес-операции и JDBC
src/main/resources/schema.sql                  # схема PostgreSQL (также создаётся при старте)
src/main/resources/seed.sql                    # необязательные U1–U5 для демонстрации
src/test/java/.../ApiIntegrationTest.java      # интеграционные HTTP-тесты PostgreSQL
pom.xml                                         # зависимости и сборка
 docker-compose.yml                             # локальный PostgreSQL 16
```

Логика разделена на HTTP-уровень, операции бизнес-логики и SQL-доступ. Для компактности учебного проекта они размещены в одном исходном файле; при расширении их целесообразно разнести по пакетам `api`, `service`, `repository`, `domain`.

## API

Защищённые операции принимают тестовый заголовок `X-User-Id`. Он имитирует уже установленную личность и не является настоящей аутентификацией. Регистрация и `GET /health` не требуют заголовка. Все тела запросов и ответы — JSON, кроме успешного удаления друга (`204 No Content`).

| Метод | Маршрут | Назначение |
|---|---|---|
| POST | `/api/users` | Регистрация без приглашения или по коду |
| GET | `/api/users/me/referral-code` | Получить постоянный реферальный код |
| GET | `/api/users/me/referrals` | Список приглашённых и количество |
| POST | `/api/friend-requests` | Отправить заявку (`recipientId`) |
| GET | `/api/friend-requests/incoming` | Входящие ожидающие заявки |
| GET | `/api/friend-requests/outgoing` | Исходящие заявки (дополнительно) |
| POST | `/api/friend-requests/{id}/accept` | Принять заявку |
| POST | `/api/friend-requests/{id}/reject` | Отклонить заявку |
| POST | `/api/friend-requests/{id}/cancel` | Отменить свою заявку (дополнительно) |
| GET | `/api/friends` | Список друзей |
| DELETE | `/api/friends/{friendId}` | Удалить друга у обоих участников |

### Примеры запросов

Регистрация пользователя:

```bash
curl -i -X POST http://localhost:8080/api/users \
  -H 'Content-Type: application/json' \
  -d '{"login":"alice"}'
```

Регистрация по коду:

```bash
curl -i -X POST http://localhost:8080/api/users \
  -H 'Content-Type: application/json' \
  -d '{"login":"bob","referralCode":"КОД_ПРИГЛАСИВШЕГО"}'
```

Получить код и приглашённых:

```bash
curl -H 'X-User-Id: 1' http://localhost:8080/api/users/me/referral-code
curl -H 'X-User-Id: 1' http://localhost:8080/api/users/me/referrals
```

Отправить заявку от пользователя 1 пользователю 2:

```bash
curl -i -X POST http://localhost:8080/api/friend-requests \
  -H 'X-User-Id: 1' -H 'Content-Type: application/json' \
  -d '{"recipientId":2}'
```

Получить входящие заявки и принять заявку с ID 1 от имени получателя 2:

```bash
curl -H 'X-User-Id: 2' http://localhost:8080/api/friend-requests/incoming
curl -i -X POST -H 'X-User-Id: 2' http://localhost:8080/api/friend-requests/1/accept
```

Отклонение, друзья и удаление:

```bash
curl -i -X POST -H 'X-User-Id: 2' http://localhost:8080/api/friend-requests/2/reject
curl -H 'X-User-Id: 1' http://localhost:8080/api/friends
curl -i -X DELETE -H 'X-User-Id: 1' http://localhost:8080/api/friends/2
```

## Правила и ограничения

- Логины уникальны без учёта регистра; повторная регистрация возвращает `409`.
- Реферальный код генерируется при регистрации, уникален и не меняется. Неизвестный код приводит к `400`; пользователь и связь приглашения не сохраняются.
- Запись пользователя и реферальной связи выполняется в одной транзакции.
- Входящие заявки показывают только `pending`. Повторная отправка той же открытой заявки возвращает существующий ID; встречная открытая заявка приводит к `409`.
- Принять/отклонить может только получатель, отменить — только отправитель. Повтор того же решения идемпотентен; противоположное решение запрещено (`409`).
- Дружба хранится единой нормализованной парой `(user_low,user_high)`, поэтому отображается обоим пользователям. Удаление повторно также возвращает `204`.
- История приглашений не зависит от дружбы и сохраняется после удаления друга.

## HTTP-коды

`200` — успешная операция; `204` — друг удалён; `400` — некорректные данные/реферальный код; `401` — отсутствует или неизвестен `X-User-Id`; `403` — нет права на действие; `404` — объект не найден; `409` — конфликт; `500` — внутренняя ошибка.

Ошибки возвращаются в формате `{"error":"описание"}`.

## SQL-модель и демонстрационные данные

Схема PostgreSQL автоматически создаётся при старте. Для ручного создания таблиц выполните `src/main/resources/schema.sql` в базе `referrals`. Для добавления демонстрационных пользователей U1–U5 выполните `seed.sql` только на пустой БД:

```bash
psql -h localhost -U referrals -d referrals -f src/main/resources/seed.sql
```

`seed.sql` явно задаёт ID 1–5 и синхронизирует identity sequence, чтобы следующие регистрации получили новые ID.

- `users`: уникальные `login` (через уникальный индекс по `LOWER(login)`) и `referral_code`.
- `referrals`: один пригласивший на приглашённого; `invited_user_id` — первичный ключ.
- `friend_requests`: сохраняет историю заявок и статусы `pending`, `accepted`, `rejected`, `cancelled`.
- `friendships`: одна запись на пару друзей с `user_low < user_high` и составным первичным ключом.

## Тестирование

Тесты используют отдельную PostgreSQL-базу `referrals_test` и очищают её таблицы перед запуском. Создайте её один раз. Если PostgreSQL запущен через Docker Compose, выполните:

```bash
docker exec referral-friends-postgres createdb -U referrals referrals_test
```

Либо используйте установленную утилиту `createdb`:

```bash
createdb -h localhost -U referrals referrals_test
```

Параметры тестовой БД можно задать переменными `TEST_DB_URL`, `TEST_DB_USER`, `TEST_DB_PASSWORD`. По умолчанию используются `jdbc:postgresql://localhost:5432/referrals_test`, пользователь `referrals` и пароль `referrals`.

После запуска PostgreSQL выполните:

```bash
mvn test
```

Тесты проверяют регистрацию, реферальную связь, заявку, принятие, двустороннюю дружбу, удаление и основные ошибки.

## План развития

1. Разнести HTTP-обработчики, сервисы, репозитории и DTO по отдельным классам.
2. Добавить миграции схемы (например, Flyway — только если допустима отдельная библиотека миграций).
3. Добавить конкурентные интеграционные тесты и защиту от гонок для конфликтующих заявок (уникальный индекс/транзакционная стратегия).
4. Заменить демонстрационный `X-User-Id` на полноценную аутентификацию, если сервис будет использоваться вне учебной проверки.
