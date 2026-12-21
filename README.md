## Слои приложения: HTTP, Service и Repository

Бизнес-логика разделена на три сервиса:

- `UserService` — регистрация пользователя, генерация уникального реферального кода и получение кода пользователя.
- `ReferralService` — получение списка приглашённых пользователей.
- `FriendService` — отправка, просмотр, принятие, отклонение и отмена заявок, получение списка друзей и удаление дружбы. Создание дружбы при принятии заявки выполняется в той же транзакции.

`Main.java` запускает HTTP-сервер и связывает контроллеры с сервисами. Контроллеры принимают HTTP-запросы, читают JSON, проверяют заголовок `X-User-Id` и формируют ответы. Исключение `ApiError` переносит ожидаемый HTTP-статус из бизнес-слоя в HTTP-слой.

Сервисы управляют Hibernate `Session` и транзакциями. Репозитории выполняют операции чтения и записи, получая `Session` от сервиса. При принятии заявки её статус и создание дружбы сохраняются в одной транзакции.

Структура пакетов:

```text
com.example.referrals/
  Main.java
  ApiError.java
  HibernateUtil.java
  service/
    UserService.java
    ReferralService.java
    FriendService.java
  repository/
    UserRepository.java
    ReferralRepository.java
    FriendRequestRepository.java
    FriendshipRepository.java
  entity/
    User.java
    Referral.java
    FriendRequest.java
    FriendRequestStatus.java
    Friendship.java
```

## Repository layer (слой доступа к данным)

Пакет `com.example.referrals.repository` содержит репозитории:

- `UserRepository` — поиск пользователей, проверка уникальности логина и реферального кода, сохранение.
- `ReferralRepository` — сохранение реферальных связей и получение приглашённых.
- `FriendRequestRepository` — сохранение и поиск заявок, получение входящих и исходящих заявок.
- `FriendshipRepository` — проверка существования дружбы, сохранение, получение списка и удаление связи.

Репозитории получают Hibernate `Session` параметром и не управляют транзакциями.
Транзакцию открывает вызывающий прикладной код. Это позволяет нескольким операциям
(например, созданию пользователя и реферальной записи) выполняться атомарно в одной транзакции.

# Referral & Friends Service

Автономный REST backend на Java 17 без Spring Boot и других комплексных серверных фреймворков. HTTP-сервер построен на JDK `HttpServer`, работа с реляционной БД — через **Hibernate ORM 6 (JPA)**, СУБД — PostgreSQL, JSON — Jackson.

## Требования

- JDK 17+
- Maven 3.8+
- Docker и Docker Compose либо установленный PostgreSQL 14+
- Интернет при первой сборке Maven для загрузки зависимостей

## Запуск PostgreSQL

Из корня проекта:

```bash
docker compose up -d postgres
```

Docker Compose создаёт БД `referrals`, пользователя `referrals`, пароль `referrals`. Данные сохраняются в volume `referrals_pgdata`.

## Сборка и запуск приложения

```bash
mvn clean test
mvn exec:java
```

Запуск всего проекта в контейнерах:

```bash
docker compose up -d
```

По умолчанию используются параметры:

- JDBC URL: `jdbc:postgresql://localhost:5432/referrals`;
- пользователь: `referrals`;
- пароль: `referrals`;
- HTTP-порт: `8080`.

Их можно изменить переменными окружения `DB_URL`, `DB_USER`, `DB_PASSWORD`, `PORT`. Например:

```bash
DB_URL=jdbc:postgresql://localhost:5432/my_referrals DB_USER=my_user DB_PASSWORD=my_password mvn exec:java
```

Hibernate при запуске регистрирует JPA-сущности и синхронизирует структуру таблиц с аннотациями (`hibernate.hbm2ddl.auto=update`). Параметр `HIBERNATE_DDL` позволяет изменить режим (`update`, `validate`, `create`, `create-drop`). Для обычного запуска рекомендуется `update`. Индекс уникальности логина без учёта регистра также создаётся при старте.

Проверка:

```bash
curl http://localhost:8080/health
```

## Структура проекта

```text
src/main/java/com/example/referrals/
  Main.java                  # запуск HTTP-сервера и маршрутизация
  controller/                # HTTP-контроллеры и общие утилиты
  ApiError.java              # ошибка приложения
  service/                   # бизнес-логика
  repository/                # доступ к данным
  HibernateUtil.java         # настройка Hibernate и SessionFactory
  entity/
    User.java                # пользователь
    Referral.java            # связь пригласивший -> приглашённый
    FriendRequest.java       # заявка в друзья
    FriendRequestStatus.java # статусы заявки
    Friendship.java          # двусторонняя дружба (одна нормализованная пара)
src/main/resources/
  schema.sql                 # SQL-схема PostgreSQL с дополнительными ограничениями
  seed.sql                   # необязательные демонстрационные пользователи U1–U5
src/test/java/.../ApiIntegrationTest.java # HTTP-интеграционные тесты
pom.xml                      # Maven-зависимости и сборка
docker-compose.yml            # PostgreSQL 16
```

## JPA-сущности и связи

- `User` — таблица `users`. Один пользователь имеет уникальный ID, логин и постоянный реферальный код.
- `Referral` — таблица `referrals`. `invitedUser` — `@OneToOne` и первичный ключ записи: приглашённый может иметь только одного пригласившего. `inviterUser` — `@ManyToOne`: один пользователь может пригласить много людей.
- `FriendRequest` — таблица `friend_requests`. Два поля `@ManyToOne` связывают заявку с отправителем и получателем. Статус хранится через `@Enumerated(EnumType.STRING)`.
- `Friendship` — таблица `friendships`. Два поля `@ManyToOne` ссылаются на участников дружбы. Пользователи всегда записываются в порядке ID (`user_low < user_high`), поэтому дружба двусторонняя и не дублируется.

Все связи с пользователями используют `FetchType.LAZY`, а операции записи выполняются в Hibernate-транзакциях.

## REST API

Защищённые операции принимают тестовый заголовок `X-User-Id`. Он имитирует текущего пользователя и не является настоящей аутентификацией. Регистрация и `GET /health` не требуют заголовка. Тела запросов и ответы — JSON, кроме успешного удаления друга (`204 No Content`).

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
| DELETE | `/api/friends/{friendId}` | Удалить дружбу у обоих участников |

### Примеры

Регистрация:

```bash
curl -i -X POST http://localhost:8080/api/users \
  -H 'Content-Type: application/json' \
  -d '{"login":"alice"}'
```

Регистрация по реферальному коду:

```bash
curl -i -X POST http://localhost:8080/api/users \
  -H 'Content-Type: application/json' \
  -d '{"login":"bob","referralCode":"КОД_ПРИГЛАСИВШЕГО"}'
```

Получение кода и списка приглашённых:

```bash
curl -H 'X-User-Id: 1' http://localhost:8080/api/users/me/referral-code
curl -H 'X-User-Id: 1' http://localhost:8080/api/users/me/referrals
```

Отправка и принятие заявки:

```bash
curl -i -X POST http://localhost:8080/api/friend-requests \
  -H 'X-User-Id: 1' -H 'Content-Type: application/json' -d '{"recipientId":2}'
curl -H 'X-User-Id: 2' http://localhost:8080/api/friend-requests/incoming
curl -i -X POST -H 'X-User-Id: 2' http://localhost:8080/api/friend-requests/1/accept
```

## Правила и HTTP-коды

- Логины уникальны без учёта регистра; повторная регистрация возвращает `409`.
- Реферальный код состоит из 8 заглавных латинских букв/цифр, генерируется при регистрации и не меняется. Неизвестный код приводит к `400`; пользователь и реферальная связь не сохраняются.
- Пользователь и запись о приглашении сохраняются в одной транзакции.
- Входящие заявки показывают только `pending`. Повторная отправка той же открытой заявки возвращает существующий ID; встречная открытая заявка приводит к `409`.
- Принять/отклонить может только получатель, отменить — только отправитель. Повтор того же решения идемпотентен; противоположное решение запрещено (`409`).
- Удаление дружбы не затрагивает реферальную историю.

`200` — успешная операция; `204` — друг удалён; `400` — некорректные данные; `401` — отсутствует/неизвестен `X-User-Id`; `403` — нет права; `404` — объект не найден; `409` — конфликт; `500` — внутренняя ошибка. Ошибки возвращаются как `{"error":"описание"}`.

## SQL-схема и демонстрационные пользователи

Для ручного создания таблиц выполните `src/main/resources/schema.sql` в базе `referrals`. Hibernate также создаёт/обновляет таблицы на старте. Скрипт `seed.sql` добавляет пользователей U1–U5 и запускается только на пустой БД:

```bash
psql -h localhost -U referrals -d referrals -f src/main/resources/seed.sql
```

## Интеграционные тесты

Тесты используют отдельную PostgreSQL-базу. Создайте её:

```bash
docker exec referral-friends-postgres createdb -U postgres referrals_test
```

Для запуска тестов используйте профиль integration из pom.xml (можно также задать собственные переменные окружения):

```bash
mvn exec:java -Pintegration # терминал 1
mvn test -Pintegration # терминал 2
```

Если `TEST_DB_URL` не задан, PostgreSQL-интеграционные тесты пропускаются. Тесты проверяют регистрацию, реферальную связь, заявку, принятие, дружбу, удаление и ошибки.

## Важно для разработки

`X-User-Id` — только упрощённая тестовая идентификация. Для реального использования потребуется полноценная аутентификация. Для промышленного управления схемой рекомендуется добавить миграции (например, Flyway) и не полагаться только на `hbm2ddl.auto=update`.


## HTTP Controller Layer

HTTP-обработка вынесена из `ApiServer` в пакет `controller`. Каждый контроллер отвечает за свою группу REST-маршрутов:

- `UserController` — регистрация и получение реферального кода текущего пользователя;
- `ReferralController` — просмотр приглашённых пользователей;
- `FriendRequestController` — отправка, просмотр, принятие, отклонение и отмена заявок;
- `FriendshipController` — список друзей и удаление дружбы;
- `HttpSupport` — общие операции чтения JSON, проверки `X-User-Id` и отправки HTTP-ответов.

`ApiServer` в `Main.java` создаёт сервисы и контроллеры, передаёт запрос подходящему контроллеру и централизованно преобразует `ApiError` в HTTP-ответ. Контроллеры не обращаются к Hibernate или репозиториям напрямую: они вызывают только сервисы.

Итоговая цепочка обработки: `HTTP request → Controller → Service → Repository → Hibernate/PostgreSQL`.
