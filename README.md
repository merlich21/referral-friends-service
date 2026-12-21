<div align="center">

# Referral & Friends Service

**REST API для реферальной программы и управления дружбой между пользователями**

`Java 17` · `PostgreSQL 16` · `Hibernate ORM 6` · `Maven` · `Docker`

</div>

---

## Содержание

- [О проекте](#referral--friends-service)
- [Требования](#требования)
- [Запуск PostgreSQL](#запуск-postgresql)
- [Сборка и запуск приложения](#сборка-и-запуск-приложения)
- [Структура проекта](#структура-проекта)
- [Архитектура](#архитектура)
- [Модель данных](#jpa-сущности-и-связи)
- [REST API](#rest-api)
- [Примеры запросов и ответов](#примеры-запросов-и-ответов)
- [Правила и HTTP-коды](#правила-и-http-коды)
- [SQL и тестовые данные](#sql-схема-и-демонстрационные-пользователи)
- [Интеграционные тесты](#интеграционные-тесты)
- [Ограничения](#важно-для-разработки)

---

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

Docker Compose создаёт БД `referrals`, пользователя `postgres`, пароль `postgres`. Данные сохраняются в volume `hackathon_referrals_pgdata`.

## Сборка и запуск приложения

```bash
mvn clean test
mvn exec:java
```

По умолчанию используются параметры:

- JDBC URL: `jdbc:postgresql://localhost:5432/referrals`;
- пользователь: `postgres`;
- пароль: `postgres`;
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
src/main/java/ru/mephi/team5/
  Main.java                         # запуск HTTP-сервера
  HibernateUtil.java                # настройка Hibernate и SessionFactory
  ApiServer.java                    # создаёт сервисы и контроллеры, передаёт запрос подходящему контроллеру и централизованно преобразует `ApiError` в HTTP-ответ
  ApiError.java                     # ошибка приложения
  controller/                       # HTTP-контроллеры и общие утилиты
    AuthController.java                 # аутентификация пользователей
    FriendRequestController.java        # отправка, просмотр, принятие, отклонение и отмена заявок
    FriendshipController.java           # список друзей и удаление дружбы
    HttpSupport.java                    # общие операции чтения JSON, проверки и отправки HTTP-ответов
    ReferralController.java             # просмотр приглашённых пользователей
    UserController.java                 # регистрация и получение реферального кода текущего пользователя
  service/                          # бизнес-логика
    AuthService.java                    # сервис авторизации
    FriendRequestPolicy.java            # принятие, отклонение и отмена заявок в друзья
    FriendService.java                  # отправка, просмотр, принятие, отклонение и отмена заявок, получение списка друзей и удаление дружбы
    JwtService.java                     # сервис JWT
    ReferralService.java                # получение списка приглашённых пользователей
    UserService.java                    # регистрация, генерация уникального реферального кода и получение кода пользователя
  repository/                       # доступ к данным:
    FriendRequestRepository.java    
    FriendshipRepository.java      
    ReferralRepository.java         
    UserRepository.java             
  entity/                           # сущности:
    User.java                           # пользователь
    Referral.java                       # связь пригласивший -> приглашённый
    FriendRequest.java                  # заявка в друзья
    FriendRequestStatus.java            # статусы заявки
    Friendship.java                     # двусторонняя дружба (одна нормализованная пара)
  security/
    PasswordHasher.java             # шифрование пароля
src/main/resources/
  schema.sql                        # SQL-схема PostgreSQL с дополнительными ограничениями
  seed.sql                          # необязательные демонстрационные пользователи U1–U5
src/test/java/mephi/team5/          # тесты
  controller/*
  service/*
curl.sh                             # Примеры HTTP-запросов и ответов, позволяющие воспроизвести обязательные сценарии из технического задания
docker-compose.yml                  # PostgreSQL 16 (запуск приложения и БД в отдельных контейнерах)
Dockerfile                          # Dockerfile для сервиса
pom.xml                             # Maven-зависимости и сборка
README.MD                           # Описание проекта
```

## Архитектура

Обработка запроса разделена на четыре уровня: HTTP-контроллеры принимают и проверяют запросы, сервисы выполняют бизнес-правила, репозитории работают с Hibernate `Session`, а Hibernate сохраняет сущности в PostgreSQL. Контроллеры не обращаются к БД напрямую.

```text
                                 HTTP / JSON
                                      ↓
                                  ApiServer
                                      ↓
                                  Controller
                                      ↓
                                   Service
                                      ↓ 
                                  Repository
                                      ↓
                                 Hibernate / JPA
                                      ↓
                                  PostgreSQL
```

![img.png](img.png)
В проекте реализованы **три сервиса**:

- `UserService` — регистрация, генерация уникального реферального кода и получение кода пользователя.
- `ReferralService` — получение списка приглашённых пользователей.
- `FriendService` — отправка, просмотр, принятие, отклонение и отмена заявок, получение списка друзей и удаление дружбы.

При принятии заявки её новый статус и создание дружеской связи выполняются в одной транзакции. HTTP-контроллеры разделены по функциональным областям: `UserController`, `ReferralController`, `FriendRequestController` и `FriendshipController`.

## JPA-сущности и связи

![img_1.png](img_1.png)

- `User` — таблица `users`. Один пользователь имеет уникальный ID, логин и постоянный реферальный код.
- `Referral` — таблица `referrals`. `invitedUser` — `@OneToOne` и первичный ключ записи: приглашённый может иметь только одного пригласившего. `inviterUser` — `@ManyToOne`: один пользователь может пригласить много людей.
- `FriendRequest` — таблица `friend_requests`. Два поля `@ManyToOne` связывают заявку с отправителем и получателем. Статус хранится через `@Enumerated(EnumType.STRING)`.
- `Friendship` — таблица `friendships`. Два поля `@ManyToOne` ссылаются на участников дружбы. Пользователи всегда записываются в порядке ID (`user_low < user_high`), поэтому дружба двусторонняя и не дублируется.

Все связи с пользователями используют `FetchType.LAZY`, а операции записи выполняются в Hibernate-транзакциях.

## REST API

Защищённые операции принимают заголовок `Authorization: Bearer`. Он имитирует текущего пользователя и не является настоящей аутентификацией. Регистрация и `GET /health` не требуют заголовка. Тела запросов и ответы — JSON, кроме успешного удаления друга (`204 No Content`).

| Метод | Маршрут                            | Назначение |
|---|------------------------------------|---|
| POST | `/api/auth/register`               | Регистрация без приглашения или по коду |
| GET | `/api/users/me/referral-code`      | Получить постоянный реферальный код |
| GET | `/api/users/me/referrals`          | Список приглашённых и количество |
| POST | `/api/friend-requests`             | Отправить заявку (`recipientId`) |
| GET | `/api/friend-requests/incoming`    | Входящие ожидающие заявки |
| GET | `/api/friend-requests/outgoing`    | Исходящие заявки (дополнительно) |
| POST | `/api/friend-requests/{id}/accept` | Принять заявку |
| POST | `/api/friend-requests/{id}/reject` | Отклонить заявку |
| POST | `/api/friend-requests/{id}/cancel` | Отменить свою заявку (дополнительно) |
| GET | `/api/friends`                     | Список друзей |
| DELETE | `/api/friends/{friendId}`          | Удалить дружбу у обоих участников |

### Примеры

Регистрация:

```bash
curl -i -X POST http://localhost:8080/api/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"login":"alice", "password": "secret"}'
```

Регистрация по реферальному коду:

```bash
curl -i -X POST http://localhost:8080/api/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"login":"bob","password": "secret", "referralCode":"КОД_ПРИГЛАСИВШЕГО"}'
```

Получение кода и списка приглашённых:

```bash
curl -H 'Authorization: Bearer $TOKEN' http://localhost:8080/api/users/me/referral-code
curl -H 'Authorization: Bearer $TOKEN' http://localhost:8080/api/users/me/referrals
```

Отправка и принятие заявки:

```bash
curl -i -X POST http://localhost:8080/api/friend-requests \
  -H 'Authorization: Bearer $TOKEN' -H 'Content-Type: application/json' -d '{"recipientId":2}'
curl -H 'Authorization: Bearer $TOKEN' http://localhost:8080/api/friend-requests/incoming
curl -i -X POST -H 'Authorization: Bearer $TOKEN' http://localhost:8080/api/friend-requests/$incoming_id/accept
```

## Примеры запросов и ответов

Все защищённые маршруты используют заголовок `Authorization: Bearer`. Ниже приведены типовые формы JSON-ответов (идентификаторы и коды в примерах условные).

**Регистрация** — `POST /api/auth/register`:

```json
{ "accessToken": "$TOKEN" }
```

Ответ `201`:

**Реферальный код** — `GET /api/users/me/referral-code`:

```json
{ "referralCode": "AB12CD34" }
```

**Приглашённые пользователи** — `GET /api/users/me/referrals`:

```json
{ "count": 1, "users": [{ "id": 2, "login": "bob" }] }
```

**Заявка в друзья** — `POST /api/friend-requests` с телом `{"recipientId":2}`:

```json
{ "id": 1, "status": "pending" }
```

**Входящие / исходящие заявки** — `GET /api/friend-requests/incoming` или `/outgoing`:

```json
{ "requests": [{ "id": 1, "senderId": 1, "status": "pending" }] }
```

Для исходящих заявок вместо `senderId` возвращается `recipientId`.

**Принятие заявки** — `POST /api/friend-requests/1/accept`:

```json
{ "id": 1, "status": "accepted" }
```

**Список друзей** — `GET /api/friends`:

```json
{ "friends": [{ "id": 2, "login": "bob" }] }
```

**Удаление друга** — `DELETE /api/friends/2`: успешный ответ `204 No Content`, без тела.

## Правила и HTTP-коды

- Логины уникальны без учёта регистра; повторная регистрация возвращает `409`.
- Реферальный код состоит из 8 заглавных латинских букв/цифр, генерируется при регистрации и не меняется. Неизвестный код приводит к `400`; пользователь и реферальная связь не сохраняются.
- Пользователь и запись о приглашении сохраняются в одной транзакции.
- Входящие заявки показывают только `pending`. Повторная отправка той же открытой заявки возвращает существующий ID; встречная открытая заявка приводит к `409`.
- Принять/отклонить может только получатель, отменить — только отправитель. Повтор того же решения идемпотентен; противоположное решение запрещено (`409`).
- Удаление дружбы не затрагивает реферальную историю.

`200` — успешная операция; `204` — друг удалён; `400` — некорректные данные; `401` — отсутствует/неизвестен; `403` — нет права; `404` — объект не найден; `409` — конфликт; `500` — внутренняя ошибка. Ошибки возвращаются как `{"error":"описание"}`.

## SQL-схема и демонстрационные пользователи

Для ручного создания таблиц выполните `src/main/resources/schema.sql` в базе `referrals`. Hibernate также создаёт/обновляет таблицы на старте. Скрипт `seed.sql` добавляет пользователей U1–U5 и запускается только на пустой БД:

```bash
psql -h localhost -U postgres -d referrals -f src/main/resources/seed.sql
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

Если `FRIEND_REQUEST_TEST_PORT` не задан, PostgreSQL-интеграционные тесты пропускаются. Тесты проверяют регистрацию, реферальную связь, заявку, принятие, дружбу, удаление и ошибки. Для подтверждения фактического выполнения задайте `FRIEND_REQUEST_TEST_PORT`; успешный запуск без этой переменной не означает, что интеграционные сценарии были выполнены. В проекте описаны автоматизированные сценарии, но фактические результаты запуска зависят от окружения и доступности тестовой БД.

## Важно для разработки

Для промышленного управления схемой рекомендуется добавить миграции (например, Flyway) и не полагаться только на `hbm2ddl.auto=update`.


## HTTP Controller Layer

HTTP-обработка вынесена из `ApiServer` в пакет `controller`. Каждый контроллер отвечает за свою группу REST-маршрутов:

- `UserController` — регистрация и получение реферального кода текущего пользователя;
- `ReferralController` — просмотр приглашённых пользователей;
- `FriendRequestController` — отправка, просмотр, принятие, отклонение и отмена заявок;
- `FriendshipController` — список друзей и удаление дружбы;
- `HttpSupport` — общие операции чтения JSON, проверки и отправки HTTP-ответов.

`ApiServer` в `Main.java` создаёт сервисы и контроллеры, передаёт запрос подходящему контроллеру и централизованно преобразует `ApiError` в HTTP-ответ. Контроллеры не обращаются к Hibernate или репозиториям напрямую: они вызывают только сервисы.

Итоговая цепочка обработки: `HTTP request → Controller → Service → Repository → Hibernate/PostgreSQL`.
