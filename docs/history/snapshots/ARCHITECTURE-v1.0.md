# Архитектура приложения «Личные финансы»

## 1. Общее описание

**Personal Finance** — монолитное веб-приложение для учёта личных финансов: счета, операции, категории, импорт банковских CSV-выписок, месячный бюджет и отчёт.

| Параметр | Значение |
| :--- | :--- |
| **Тип** | Монолит (backend + frontend + БД) |
| **Стек** | Java 21, Spring Boot 3.3.5, PostgreSQL 16+, Spring Data JPA / Hibernate (`ddl-auto: validate`), Liquibase, Thymeleaf 3.x, Spring Security (form login / session), Maven |
| **Источник истины** | `docs/SPEC.md` |

**Ключевые принципы:**
- **Изоляция по пользователю:** все сущности содержат `user_id`; данные строго разделены.
- **Операции только через импорт:** ручное создание отсутствует — гарантия целостности данных за день.
- **Категория — на уровне операции:** импорт проставляет `category_id = NULL`; пользователь размечает вручную после импорта (файл содержит разнородные операции).
- **Слияние (union) дня:** импорт только добавляет недостающие операции, существующие не удаляются. Защищает от дублей и потери данных при импорте более старой (неполной) выписки.
- **Автоматический поиск переводов** (окно 1 день): пары списание/зачисление между своими счетами находятся без подтверждения.
- **Одна валюта:** RUB, мультивалютность не поддерживается.

---

## 2. Архитектурный стиль

**Слоистая архитектура:** `Controller → Service → Repository`.

- Бизнес-логика **только** в Service-слое; контроллеры принимают запросы, валидируют вход и формируют ответ; репозитории — только доступ к данным.
- `@Transactional` — на сервисных методах (для импорта `rollbackFor = Exception.class`), не на контроллерах.
- Изоляция: сервисные методы принимают `userId` (из `SecurityContext`) и используют его в запросах репозитория.

**Пакеты** (`org.example.personalfinance`): `config`, `user`, `account`, `category`, `operation`, `importcsv` (parser/service/entity/repository/controller), `transfer`, `budget`, `report`. Внутри каждого модуля — слои `entity` / `repository` / `service` / `controller`.

---

## 3. Модель данных

| Таблица | Назначение | Ключевые поля |
| :--- | :--- | :--- |
| `users` | Пользователи | `id`, `email` (UNIQUE), `password_hash` |
| `accounts` | Финансовые счета | `id`, `user_id`, `name`, `type`, `balance` |
| `categories` | Классификаторы | `id`, `user_id`, `name`, `direction` (INCOME/EXPENSE), `parent_id` |
| `operations` | Транзакции | `id`, `user_id`, `account_id`, `category_id` (nullable), `operation_date`, `amount`, `description`, `type`, `transfer_group_id`, `import_batch_id` |
| `import_batches` | Аудит импортов | `id`, `user_id`, `account_id`, `filename`, `imported_at`, `added_count`, `touched_days_count`, `error_count` |
| `transfer_groups` | Группы переводов | `id` (UUID), `user_id` |
| `budgets` | Месячные бюджеты | `id`, `user_id`, `year_month`, `category_id`, `limit_amount` |

**Ограничения:** `UNIQUE (users.email)`; `UNIQUE (accounts.user_id, name)`; `UNIQUE (categories.user_id, name)`; `UNIQUE (budgets.user_id, year_month, category_id)`. **НЕТ** `UNIQUE (account_id, operation_date, amount, description)` — возможны две одинаковые покупки в один день.

---

## 4. Критические компоненты

### 4.1. Импорт CSV (`importcsv`)

`ImportController (POST /import, multipart + accountId) → ImportService → CsvParser`, после вставки — `TransferMatcher`.

Алгоритм (одна транзакция на файл, при ошибке — откат всего импорта):
1. Валидация заголовка; парсинг строк, группировка по `date`.
2. Для каждого дня:
   - **advisory-lock** `(account_id, date)` (`DayLock`, `pg_advisory_xact_lock`) — сериализация параллельных импортов одного дня (SPEC 4.6.5);
   - если есть **хотя бы одна невалидная строка** — день пропускается целиком (частичный импорт дня недопустим), `error_count++`;
   - построить мультимножество операций дня из файла (ключ = сумма + описание) и такое же из БД по счёту;
   - для каждого ключа добавить только недостающие копии: `delta = max(0, count_файл − count_БД)`; **ничего не удалять**;
   - новые операции создаются с `category_id = NULL`.
3. Запись `import_batch` (counters: `added_count`, `touched_days_count`, `error_count`).
4. Запуск поиска переводов.

Слияние дня выполняется **до** поиска переводов. Так как импорт только добавляет операции, пары переводов не «осиротеют», а результат не зависит от порядка импорта (импорт старой выписки после новой не теряет данные).

**Конкурентность (SPEC 4.6.5):** дельта дня вычисляется под транзакционным advisory-lock'ом PostgreSQL на пару `(account_id, date)` (`DayLock.lock`, вызывается до чтения существующих операций дня). Блокировка удерживается до конца транзакции импорта и снимается автоматически при commit/rollback, поэтому два параллельных импорта одного `(счёт, день)` выполняются последовательно и не могут задвоить операции.

### 4.2. Переводы (`transfer`)

`TransferMatcher.matchTransfers()` — автоматический, жадный поиск пар:
1. Кандидаты (в пределах `user_id`): расход `amount < 0` на счёте A, доход `amount > 0` на счёте B, `A ≠ B`, `|amount_A| = amount_B`, `|date_A − date_B| ≤ 1`, `transfer_group_id IS NULL`, `type ≠ TRANSFER`.
2. Приоритет: сначала одна дата, затем разница в 1 день; при неоднозначности — по минимальному `id`.
3. При совпадении: создать `TransferGroup` (UUID), проставить `type = TRANSFER` и `transfer_group_id`, очистить категорию.

Разрыв пары — `POST /operations/{id}/break-transfer` (кнопка «Это не перевод» в списке операций): `type` восстанавливается до `INCOME`/`EXPENSE` по знаку суммы, `transfer_group_id = NULL`, группа перевода удаляется. Операция ищется с фильтром по `user_id` — разорвать можно только перевод текущего пользователя. Поиск никогда не выходит за пределы `user_id`.

### 4.3. Отчёт и бюджет (`report`, `budget`)

- В отчёт и бюджет **не попадают** операции с `type = TRANSFER`.
- Доходы: `SUM(amount)` где `amount > 0` и `type = INCOME`; расходы: `SUM(ABS(amount))` где `amount < 0` и `type = EXPENSE`.
- Разбивка по категориям: `GROUP BY category_id`; `NULL` отображается как «Без категории».
- Бюджет: запрет на INCOME-категорию; расчёт факта/остатка/процента. `BudgetService.getWithActuals()`.

---

## 5. Безопасность

- **Spring Security** (form login `/login`, `/logout`, `/register`): `UsernamePasswordAuthenticationFilter` → аутентификация по таблице `users`, BCrypt; `UserDetailsService` грузит пользователя по email.
- **Доступ:** `/register`, `/login`, `/css/**`, `/js/**` → `permitAll`; `/**` → `authenticated`.
- **Изоляция данных:** либо проверка владения в сервисе (`findByIdAndUserId`, иначе `AccessDeniedException`), либо derived-запросы вида `Optional<Account> findByIdAndUserId(Long id, Long userId)`.

---

## 6. Конфигурация

`application.yml`: datasource PostgreSQL (`finance_db`), `jpa.hibernate.ddl-auto: validate`, `liquibase.enabled: true`, changelog `classpath:db/changelog/db.changelog-master.yaml`, `thymeleaf.cache: false` (dev).

**Liquibase:** `db.changelog-master.yaml` + `include` на `NNNN-short-description.yaml` (001 users, 002 accounts, 003 categories, 004 import_batches, 005 transfer_groups, 006 operations, 007 budgets). Изменения схемы — только через changesets; `validate` не даст стартовать при расхождении сущностей и схемы.

---

## 7. Обработка ошибок

`BusinessException` (base) → `ValidationException` (400), `NotFoundException` (404), `AccessDeniedException` (403), `ImportException` (CSV-ошибки). Через `@ControllerAdvice`. Для импорта возможен частичный результат (пропущенные невалидные дни отражаются в counters).

---

## 8. Тестирование

Пирамида: unit (JUnit 5 + Mockito + AssertJ) и интеграционные тесты (Testcontainers + PostgreSQL, предпочтительнее H2).

Обязательные сценарии: слияние дня (недостающие добавляются, существующие не удаляются); импорт более старой выписки после новой (без потери данных); невалидный день пропускается целиком; идемпотентность; две одинаковые покупки в один день сохраняются обе; пустой файл / неверный заголовок; пары переводов (в одном файле, из разных файлов, окно 1 день, разрыв пары); отчёт без TRANSFER, разбивка по категориям (NULL → «Без категории»), пустой месяц; запрет бюджета на INCOME-категорию; изоляция пользователей A/B.

---

## 9. Ключевые решения

| Решение | Вариант | Обоснование |
| :--- | :--- | :--- |
| Создание операций | Только импорт | Ручное создание ломает целостность данных за день |
| Категория операции | `NULL` при импорте, разметка вручную | Файл содержит разнородные операции; одна категория на файл искажает бюджет/отчёт |
| Дедупликация | Слияние (union) дня | Добавляет недостающие копии по мультимножеству, не удаляя существующие |
| Переводы | Автоматический поиск | Не требует ручного сопоставления; жадный алгоритм с приоритетом по дате |
| Валюта | RUB фиксированная | Упрощение MVP |
| Откат импорта | Не поддерживается | `import_batches` — только аудит; удаление операций запрещено |
| UNIQUE на операциях | Нет | Возможны две одинаковые покупки в один день |
| Hibernate ddl-auto | `validate` | Схема только через Liquibase |
| Тестирование БД | Testcontainers + PostgreSQL | Тесты на реальной БД, без несовместимости с H2 |
| DTO | Java records | Immutable, без проблем equals/hashCode на сущностях |
