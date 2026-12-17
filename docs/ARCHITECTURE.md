# Архитектура приложения «Личные финансы»

## 1. Общее описание

**Personal Finance** — монолитное веб-приложение для учёта личных финансов. Единая точка учёта операций по всем счетам пользователя с автоматизированным импортом из банковских CSV-выписок, планированием бюджета и формированием отчётов.

| Параметр | Значение |
| :--- | :--- |
| **Тип** | Монолит (backend + frontend + БД) |
| **Язык** | Java 21 |
| **Фреймворк** | Spring Boot 3.3.5 |
| **БД** | PostgreSQL 16+ |
| **ORM** | Spring Data JPA / Hibernate (`ddl-auto: validate`) |
| **Миграции** | Liquibase |
| **Frontend** | Thymeleaf 3.x |
| **Безопасность** | Spring Security (form login / session) |
| **Сборка** | Maven |

### Ключевые принципы

- **Изоляция по пользователю:** все сущности содержат `user_id`, данные строго разделены.
- **Операции только через импорт:** ручное создание операций отсутствует — это гарантирует целостность данных за день.
- **Категория — на уровне операции:** импорт не проставляет категорию (`category_id = NULL`); пользователь размечает операции вручную после импорта. Одна категория на файл недопустима, т.к. файл содержит разнородные операции.
- **Автоматический поиск переводов:** пары списание/зачисление между своими счетами находятся автоматически (окно 1 день).
- **Слияние дня при импорте:** импорт работает в режиме **слияния (union) дня** — операции из файла только добавляются, существующие не удаляются. Это гарантирует отсутствие дублей и защищает от потери данных при импорте более старой (неполной) выписки.
- **Одна валюта:** RUB, мультивалютность не поддерживается.

---

## 2. Архитектурный стиль

### 2.1. Слоистая архитектура

```
┌─────────────────────────────────────────────────┐
│                 Web Layer                       │
│         (Thymeleaf Templates + Controllers)     │
├─────────────────────────────────────────────────┤
│              Service Layer                      │
│       (Business logic, transactions)            │
├─────────────────────────────────────────────────┤
│           Repository Layer                      │
│        (Spring Data JPA interfaces)             │
├─────────────────────────────────────────────────┤
│              Domain Layer                       │
│          (JPA Entities, DTOs)                   │
├─────────────────────────────────────────────────┤
│            Infrastructure Layer                 │
│   (PostgreSQL, Liquibase, Spring Security)      │
└─────────────────────────────────────────────────┘
```

**Правила:**

- `Controller → Service → Repository` — строгий порядок вызовов.
- Бизнес-логика **только** в Service-слое.
- Контроллеры только принимают запросы, валидируют входные данные и формируют ответы.
- Репозитории только обеспечивают доступ к данным.
- `@Transactional` на сервисных методах, не на контроллерах.

### 2.2. Пакетная структура

```
org.example.personalfinance/
├── config/                    # Конфигурация Spring
│   ├── SecurityConfig.java    # Spring Security настройки
│   ├── JpaConfig.java         # JPA/Hibernate конфигурация
│   └── LiquibaseConfig.java   # Liquibase конфигурация
│
├── user/                      # Пользователи и аутентификация
│   ├── entity/
│   │   └── User.java
│   ├── repository/
│   │   └── UserRepository.java
│   ├── service/
│   │   └── UserService.java
│   └── controller/
│       └── AuthController.java
│
├── account/                   # Счета
│   ├── entity/
│   │   └── Account.java
│   ├── repository/
│   │   └── AccountRepository.java
│   ├── service/
│   │   └── AccountService.java
│   └── controller/
│       └── AccountController.java
│
├── category/                  # Категории
│   ├── entity/
│   │   └── Category.java
│   ├── repository/
│   │   └── CategoryRepository.java
│   ├── service/
│   │   └── CategoryService.java
│   └── controller/
│       └── CategoryController.java
│
├── operation/                 # Операции
│   ├── entity/
│   │   └── Operation.java
│   ├── repository/
│   │   └── OperationRepository.java
│   ├── service/
│   │   └── OperationService.java
│   └── controller/
│       └── OperationController.java
│
├── importcsv/                 # Импорт CSV
│   ├── parser/
│   │   └── CsvParser.java     # Парсер CSV (Apache Commons CSV)
│   ├── service/
│   │   └── ImportService.java # Импорт, слияние дня, валидация
│   ├── entity/
│   │   └── ImportBatch.java
│   ├── repository/
│   │   └── ImportBatchRepository.java
│   └── controller/
│       └── ImportController.java
│
├── transfer/                  # Переводы
│   ├── entity/
│   │   └── TransferGroup.java
│   ├── repository/
│   │   └── TransferGroupRepository.java
│   └── service/
│       └── TransferMatcher.java # Автоматический поиск пар
│
├── budget/                    # Бюджеты
│   ├── entity/
│   │   └── Budget.java
│   ├── repository/
│   │   └── BudgetRepository.java
│   ├── service/
│   │   └── BudgetService.java
│   └── controller/
│       └── BudgetController.java
│
└── report/                    # Отчёты
    ├── service/
    │   └── MonthlyReportService.java
    └── controller/
        └── ReportController.java
```

---

## 3. Модель данных

### 3.1. ER-диаграмма (текстовое описание)

```
┌──────────┐       ┌──────────────┐       ┌──────────┐
│  users   │ 1───* │  accounts    │       │categories│
├──────────┤       ├──────────────┤       ├──────────┤
│ id (PK)  │       │ id (PK)      │       │ id (PK)  │
│ email    │       │ user_id (FK) │       │ user_id  │
│ pw_hash  │       │ name         │       │ name     │
│ created  │       │ type         │       │ direction│
│ updated  │       │ balance      │       │parent_id │
└──────────┘       │ created      │       │ created  │
                   │ updated      │       │ updated  │
                   └──────┬───────┘       └──────────┘
                          │
                   ┌──────┴───────┐         ┌──────────────┐
                   │  operations  │*───────*│ import_batches│
                   ├──────────────┤         ├──────────────┤
                   │ id (PK)      │         │ id (PK)      │
                   │ user_id (FK) │         │ user_id (FK) │
                   │ account_id(FK)│        │ account_id(FK)│
                   │ category_id  │         │ filename     │
                   │ op_date      │         │ imported_at  │
                   │ amount       │         │ added_count  │
                   │ description  │         │ touched_days │
                   │ type         │         │ error_count  │
                   │ xfer_group   │         └──────────────┘
                   │ import_batch │
                   │ created      │
                   │ updated      │
                   └──────┬───────┘
                          │
                   ┌──────┴───────┐         ┌──────────┐
                   │transfer_groups│1───*    │  budgets │
                   ├──────────────┤         ├──────────┤
                   │ id (UUID PK) │         │ id (PK)  │
                   │ user_id (FK) │         │ user_id  │
                   │ created      │         │ year_month│
                   └──────────────┘         │ cat_id   │
                                            │ limit    │
                                            │ created  │
                                            │ updated  │
                                            └──────────┘
```

### 3.2. Описание таблиц

| Таблица | Назначение | Ключевые поля |
| :--- | :--- | :--- |
| `users` | Пользователи системы | `id`, `email`, `password_hash` |
| `accounts` | Финансовые счета | `id`, `user_id`, `name`, `type`, `balance` |
| `categories` | Классификаторы операций | `id`, `user_id`, `name`, `direction`, `parent_id` |
| `operations` | Транзакции по счетам | `id`, `user_id`, `account_id`, `category_id`, `operation_date`, `amount`, `description`, `type`, `transfer_group_id`, `import_batch_id` |
| `import_batches` | История импортов CSV | `id`, `user_id`, `account_id`, `filename`, `imported_at`, `added_count`, `touched_days_count`, `error_count` |
| `transfer_groups` | Группы переводов | `id` (UUID), `user_id` |
| `budgets` | Месячные ��юджеты | `id`, `user_id`, `year_month`, `category_id`, `limit_amount` |

### 3.3. Ограничения целостности

- `UNIQUE (users.email)` — уникальная почта.
- `UNIQUE (accounts.user_id, accounts.name)` — уникальное имя счёта на пользователя.
- `UNIQUE (categories.user_id, categories.name)` — уникальное имя категории на пользователя.
- `UNIQUE (budgets.user_id, budgets.year_month, budgets.category_id)` — один бюджет на месяц-категорию.
- **НЕТ** `UNIQUE (account_id, operation_date, amount, description)` — возможны две одинаковые покупки в один день.

---

## 4. Компоненты и их взаимодействие

### 4.1. Компонент аутентификации (`user`)

```
┌─────────────┐     ┌──────────────┐     ┌──────────────┐
│ AuthController│────▶│ UserService  │────▶│UserRepository│
│ /register    │     └──────────────┘     └──────────────┘
│ /login       │
│ /logout      │
└──────┬───────┘
       │
       ▼
┌──────────────┐
│ SecurityCtx  │ ← Spring Security session
└──────────────┘
```

**Ответственность:** регистрация, вход, выход. `SecurityContext` используется для получения `userId` во всех остальных компонентах.

### 4.2. Компонент счетов (`account`)

```
┌──────────────────┐     ┌─────────────────┐     ┌──────────────────┐
│ AccountController │────▶│ AccountService   │────▶│AccountRepository │
│ GET/POST/PUT/DEL  │     │ create, update,  │     │ findByUserId()   │
│ (user-scoped)     │     │ delete (if no   │     │ findByIdAndUser  │
└──────────────────┘     │  operations)     │     └──────────────────┘
                         └─────────────────┘
```

**Ответственность:** CRUD счетов с проверкой владения (`user_id`).

### 4.3. Компонент категорий (`category`)

```
┌───────────────────┐     ┌──────────────────┐     ┌───────────────────┐
│ CategoryController │────▶│ CategoryService   │────▶│CategoryRepository │
│ GET/POST/PUT/DEL   │     │ create, update,   │     │ findByUserId()    │
│ (user-scoped)      │     │ delete (if no     │     │ findByIdAndUser   │
└────────────────────┘     │  operations)      │     └───────────────────┘
                           └──────────────────┘
```

**Ответственность:** CRUD категорий с проверкой направления (`INCOME`/`EXPENSE`).

### 4.4. Компонент импорта CSV (`importcsv`) — КРИТИЧЕСКИЙ

```
┌──────────────────┐     ┌─────────────────┐     ┌──────────────────┐
│ImportController  │────▶│  ImportService   │────▶│CsvParser         │
│ POST /import      │     │                  │     │ parse(csv)       │
│ multipart file    │     │ 1. validate CSV  │     │ group by date    │
│ + accountId       │     │ 2. parse & group │     └──────────────────┘
│ (no categoryId)   │     │ 3. merge days    │
│                   │     │ 4. persist ops   │
│                   │     │ 5. create batch  │
│                   │     │ 6. match transfers│
└──────────────────┘     └────────┬─────────┘
                                  │
                        ┌─────────▼──────────┐
                        │ TransferMatcher     │
                        │ matchTransfers()    │
                        └────────────────────┘
```

**Алгоритм импорта:**

```
┌──────────────┐
│  Upload CSV   │
└──────┬───────┘
       │
       ▼
┌──────────────────┐
│ Validate header   │  ← "date;amount;description"
└──────┬───────────┘
       │
       ▼
┌──────────────────┐
│ Parse rows        │  ← Apache Commons CSV
│ Group by date     │  ← Map<Date, List<CsvRow>>
└──────┬───────────┘
       │
       ▼
┌──────────────────────────────────┐
│ For each day:                    │
│  ├─ Check validity (all rows OK) │
│  │   └─ NO → skip day, error++  │
│  └─ YES →                        │
│       ├─ Build multiset from file│
│       │   (key=amount+desc,count)│
│       ├─ Load existing ops for   │
│       │   (account, date) → multiset
│       ├─ For each key:           │
│       │   delta = max(0,         │
│       │   count_file − count_db) │
│       │   → INSERT delta copies  │
│       │     (category_id = NULL) │
│       └─ Never DELETE anything   │
└──────┬───────────────────────────┘
       │
       ▼
┌──────────────────┐
│ Create ImportBatch│  ← audit record
│ (added,          │
│  touched_days,   │
│  errors)         │
└──────┬───────────┘
       │
       ▼
┌──────────────────┐
│ Match transfers   │  ← TransferMatcher
└──────────────────┘
```

**Важно (категория при импорте):** операции создаются без категории (`category_id = NULL`) — категория задаётся на уровне отдельной операции и проставляется пользователем вручную после импорта. Импорт не принимает единую категорию на файл, т.к. файл содержит разнородные операции (например, зарплата и кофе).

**Важно (устойчивость к повторному импорту):** слияние дня выполняется **до** `Match transfers`.
Импорт только **добавляет** недостающие операции и **никогда не удаляет** существующие, поэтому
пары переводов не «осиротеют»: обе половины остаются в БД. После вставки запускается обычный поиск
пар, который находит переводы среди новых операций; ранее найденные пары (`type = TRANSFER`) не трогаются.
Благодаря этому импорт более старой (неполной) выписки после новой не теряет данные, и результат
не зависит от порядка импорта.

### 4.5. Компонент переводов (`transfer`)

```
┌──────────────────┐     ┌──────────────────┐     ┌────────────────────┐
│OperationController│    │TransferMatcher    │     │OperationRepository │
│ POST break-transfer│   │matchTransfers()   │     │ findCandidates()   │
│ (user-scoped)      │   │                  │     │ updateTransferGroup│
└───────────────────┘   └──────────────────┘     └────────────────────┘
```

**Алгоритм поиска пар:**

```
1. Find candidates (same user):
   - expense: amount < 0, account A
   - income:  amount > 0, account B, A ≠ B
   - |amount_A| = amount_B
   - |date_A - date_B| ≤ 1
   - transfer_group_id IS NULL
   - type ≠ TRANSFER

2. Sort by priority:
   - Same date first
   - Then 1-day difference
   - Tiebreak: by id ascending

3. Greedy matching:
   - Create TransferGroup (UUID)
   - Set type = TRANSFER, transfer_group_id
   - Clear category
```

**Устойчивость к повторному импорту:**
- `matchTransfers` вызывается **после** слияния дня (см. 4.4). Поскольку импорт только добавляет операции и ничего не удаляет, существующие переводы не «осиротеют»: обе половины остаются в БД.
- Кандидаты ограничены `transfer_group_id IS NULL AND type <> 'TRANSFER'`. Ранее найденные пары не пересобираются; среди новых операций поиск выполняется обычным образом.
- Сценарий: импорт двух счетов → пара найдена; повторный импорт одного счёта → пара остаётся `TRANSFER`, лишних операций не появляется.

### 4.6. Компонент отчётов (`report`)

```
┌────────────────────┐     ┌──────────────────────┐     ┌───────────────────┐
│ReportController    │────▶│MonthlyReportService   │────▶│OperationRepository│
│ GET /reports/monthly│    │                      │     │ custom queries     │
│ ?month=YYYY-MM     │    │ 1. Sum INCOME         │     │ (JPQL @Query)     │
│                    │    │ 2. Sum EXPENSE         │     │                    │
│                    │    │ 3. Breakdown by cat    │     └───────────────────┘
│                    │    │    (NULL → «Без кат.») │
│                    │    │ 4. Calculate balance   │
│                    │    │ (exclude TRANSFER)     │
└────────────────────┘     └──────────────────────┘
```

### 4.7. Компонент бюджетов (`budget`)

```
┌───────────────────┐     ┌──────────────────┐     ┌────────────────────┐
│BudgetController   │────▶│ BudgetService     │────▶│BudgetRepository    │
│ GET/POST/PUT/DEL   │     │ create, update,  │     │ findByUserAndMonth │
│ (user-scoped)      │     │ getWithActuals   │     │                    │
└────────────────────┘     │ (limit, fact,    │     └────────────────────┘
                           │ remaining, %)    │
                           └──────────────────┘
```

---

## 5. Диаграммы потоков данных

### 5.1. Полный цикл импорта

```
┌────────┐   CSV file    ┌─────────────┐
│  User  │ ─────────────▶│ ImportCtrl  │
│        │               │  /import    │
└────────┘               └──────┬──────┘
                                │
                                ▼
                       ┌────────────────┐
                       │  ImportService  │
                       │  @Transactional │
                       └──┬───────┬──────┘
                          │       │
               ┌──────────┘       └──────────┐
               ▼                              ▼
       ┌───────────────┐            ┌─────────────────┐
       │  CsvParser     │            │  TransferMatcher │
       │  parse & group │            │  matchTransfers  │
       └───────┬────────┘            └────────┬────────┘
               │                               │
               ▼                               ▼
       ┌──────────────────┐           ┌────────────────┐
       │ OperationRepo     │           │TransferGroupRepo│
       │ saveAll (merge)   │           │ save            │
       └────────┬─────────┘           └────────────────┘
                │
                ▼
       ┌──────────────────┐
       │ImportBatchRepo    │
       │ save audit record  │
       └──────────────────┘
```

### 5.2. Формирование отчёта

```
┌────────┐  month=YYYY-MM  ┌────────────────┐
│  User  │ ───────────────▶│ReportController│
└────────┘                  └───────┬────────┘
                                    │
                                    ▼
                           ┌──────────────────┐
                           │MonthlyReportService│
                           │                    │
                           │  INCOME sum:       │
                           │  SUM(amount) WHERE  │
                           │  type='INCOME' AND  │
                           │  month=? AND user=? │
                           │                    │
                           │  EXPENSE sum:       │
                           │  SUM(ABS(amount))   │
                           │  WHERE type='EXP'   │
                           │                    │
                           │  Category breakdown:│
                           │  GROUP BY category  │
                           └──────┬─────────────┘
                                  │
                                  ▼
                           ┌──────────────┐
                           │ DTO + Thymeleaf│
                           │ render page   │
                           └──────────────┘
```

---

## 6. Безопасность

### 6.1. Spring Security конфигурация

```
┌─────────────────────────────────────────┐
│           Spring Security Filter Chain   │
├─────────────────────────────────────────┤
│ 1. UsernamePasswordAuthenticationFilter │
│    → form login (/login)                │
│    → authenticate against users table   │
│                                         │
│ 2. AuthorizationManager (request map)   │
│    /register → permitAll                │
│    /login, /css/**, /js/** → permitAll  │
│    /** → authenticated                  │
│                                         │
│ 3. UserDetailsService                   │
│    → load User by email                 │
│    → BCrypt password encoder            │
└─────────────────────────────────────────┘
```

### 6.2. Изоляция данных

```
Service layer pattern:

  @Service
  class AccountService {
      Account findByIdAndCurrentUser(Long id, Long userId) {
          Account acc = repo.findById(id)
              .orElseThrow(NotFoundException::new);
          if (!acc.getUserId().equals(userId)) {
              throw new AccessDeniedException();
          }
          return acc;
      }
  }

  // Или через Spring Data JPA:
  interface AccountRepository extends JpaRepository<Account, Long> {
      Optional<Account> findByIdAndUserId(Long id, Long userId);
      List<Account> findByUserIdOrderByCreatedDesc(Long userId);
  }
```

---

## 7. Конфигурация

### 7.1. application.yml

```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/finance_db
    username: ${DB_USER}
    password: ${DB_PASS}
  jpa:
    hibernate:
      ddl-auto: validate
    show-sql: false
    properties:
      hibernate:
        format_sql: true
  liquibase:
    enabled: true
    change-log: classpath:db/changelog/db.changelog-master.yaml
  thymeleaf:
    cache: false  # dev mode
```

### 7.2. Liquibase структура

```
src/main/resources/db/changelog/
├── db.changelog-master.yaml
├── 001-create-users-table.yaml
├── 002-create-accounts-table.yaml
├── 003-create-categories-table.yaml
├── 004-create-import-batches-table.yaml
├── 005-create-transfer-groups-table.yaml
├── 006-create-operations-table.yaml
└── 007-create-budgets-table.yaml
```

---

## 8. DTO и маппинг

### 8.1. DTO-классы (Java 25 records)

```java
// Импорт
record ImportRequest(Long accountId, MultipartFile file) {}record ImportResult(int added, int touchedDays, int errors) {}

// Операции
record OperationDto(
    Long id, Long accountId, Long categoryId,
    LocalDate operationDate, BigDecimal amount,
    String description, OperationType type,
    String transferGroupId) {}

record OperationUpdateDto(Long categoryId, String description) {}

// Отчёт
record MonthlyReport(
    String month,
    BigDecimal totalIncome,
    BigDecimal totalExpense,
    BigDecimal balance,
    List<CategoryBreakdown> incomeBreakdown,
    List<CategoryBreakdown> expenseBreakdown) {}

record CategoryBreakdown(
    String categoryName,
    BigDecimal total,
    double percent,
    long count) {}

// Бюджет
record BudgetDto(
    Long id, Long categoryId, String categoryName,
    BigDecimal limitAmount,
    BigDecimal actualAmount,
    BigDecimal remaining,
    double percentUsed) {}
```

### 8.2. Мапперы

```
Entity ↔ DTO (manual mapper / record constructor)
Controller (DTO) ←→ Service (DTO) ←→ Repository (Entity)
```

---

## 9. Обработка ошибок

```
┌──────────────────────────────────────────┐
│           Exception Hierarchy             │
├──────────────────────────────────────────┤
│  BusinessException (base)                │
│   ├─ ValidationException (bad input)     │
│   ├─ NotFoundException (404)             │
│   ├─ AccessDeniedException (403)         │
│   └─ ImportException (CSV errors)        │
│                                          │
│  @ControllerAdvice → ResponseEntity       │
│  - ValidationException → 400 + message   │
│  - NotFoundException → 404               │
│  - AccessDeniedException → 403           │
│  - ImportException → 200 + error details │
│    (частичный импорт возможен)           │
└──────────────────────────────────────────┘
```

---

## 10. Тестирование

### 10.1. Стратегия

```
┌──────────────────────────────────────────┐
│              Test Pyramid                 │
├──────────────────────────────────────────┤
│        /\  Integration tests (IT)         │
│       /  \  (Testcontainers + PostgreSQL) │
│      /    \                              │
│     / Unit tests (JUnit 5)               │
│    / (Mockito + AssertJ)                 │
│   /                                      │
│  /______________________________________\│
│  Controller  Service  Repository         │
└──────────────────────────────────────────┘
```

### 10.2. Критические тестовые сценарии

| Модуль | Тест |
| :--- | :--- |
| **ImportService** | Слияние дня: недостающие операции дня добавляются, существующие не удаляются |
| **ImportService** | Импорт более старой (неполной) выписки после новой: данные не теряются, результат не зависит от порядка |
| **ImportService** | Невалидный день: весь день пропускается, остальные импортируются |
| **ImportService** | Идемпотентность: повторный импорт того же файла — без дублей |
| **ImportService** | Две одинаковые покупки в один день сохраняются обе |
| **ImportService** | Пустой файл / неверный заголовок → ошибка |
| **TransferMatcher** | Пара в одном файле: списание + зачисление → TRANSFER |
| **TransferMatcher** | Пара из разных файлов: операция остаётся до следующего импорта |
| **TransferMatcher** | Окно 1 день: разница дат = 1 → пара находится |
| **TransferMatcher** | Повторный импорт одного счёта из пары: перевод остаётся TRANSFER, операция не становится доходом/расходом |
| **TransferMatcher** | Разрыв пары: `break-transfer` → INCOME/EXPENSE |
| **MonthlyReportService** | Доходы/расходы без TRANSFER |
| **MonthlyReportService** | Разбивка по категориям; операции без категории — строкой «Без категории» |
| **MonthlyReportService** | Разбивка по категориям |
| **MonthlyReportService** | Пустой месяц → нули |
| **BudgetService** | Запрет бюджета на INCOME-категорию |
| **Security** | Пользователь A не видит данные пользователя B |

---

## 11. Диаграмма развёртывания

```
┌──────────────────────────────────────────────────┐
│                 Application Server                │
│                                                   │
│  ┌────────────────────────────────────────────┐  │
│  │         Spring Boot Application            │  │
│  │                                            │  │
│  │  ┌──────────────┐  ┌────────────────────┐ │  │
│  │  │  Web Layer   │  │   Business Logic   │ │  │
│  │  │(Thymeleaf+  │→│   (Services)         │ │  │
│  │  │ Control)     │  │                    │ │  │
│  │  └──────────────┘  │  Import Transfer   │ │  │
│  │                    │  Report Budget     │ │  │
│  │                    └────────────────────┘ │  │
│  │                        │                   │  │
│  │                 ┌──────▼────────────────┐  │  │
│  │                 │  Spring Data JPA      │  │  │
│  │                 │  (Repositories)       │  │  │
│  │                 └───────────────────────┘  │  │
│  └────────────────────────────────────────────┘  │
│                        │                          │
└────────────────────────┼──────────────────────────┘
                         │ JDBC
                         ▼
              ┌──────────────────────┐
              │   PostgreSQL 16+     │
              │   finance_db         │
              │   (Liquibase mgmt)   │
              └──────────────────────┘
```

---

## 12. Ключевые решения и обоснование

| Решение | Вариант | Обоснование |
| :--- | :--- | :--- |
| **Создание операций** | Только импорт | Ручное создание ломает целостность данных за день |
| **Категория операции** | Не задаётся при импорте (`NULL`), размечается вручную | Один файл содержит разнородные операции; одна категория на файл искажает бюджеты и отчёт. Формат файла не меняется |
| **Дедупликация** | Слияние (union) дня | Добавляет недостающие операции по мультимножеству (ключ+количество), не удаляя существующие; защищает от потери данных при импорте старой выписки и поддерживает одинаковые покупки в один день |
| **Слияние дня и переводы** | Ничего не удалять | Импорт только добавляет операции, поэтому пары переводов не «осиротеют»; поиск пар запускается заново и находит переводы среди новых операций |
| **Переводы** | Автоматический поиск | Пользователь не ищет пары вручную; алгоритм жадный с приоритетом по дате |
| **Валюта** | RUB фиксированная | Упрощение MVP; мультивалютность не требуется |
| **Откат импорта** | Не поддерживается | `import_batches` — только аудит; удаление операций запрещено |
| **Исправление/удаление банком** | Не отражается | Формат без ID строки не отличает удаление операции от неполного снимка; режим слияния только добавляет |
| **UNIQUE на операциях** | Нет | В один день возможны две одинаковые покупки |
| **Hibernate ddl-auto** | `validate` | Схема должна совпадать с сущностями; изменения только через Liquibase |
| **Тестирование БД** | Testcontainers + PostgreSQL | Исключает несовместимость с H2; тесты работают на реальной БД |
| **DTO** | Java 25 records | Immutable, concise, no Lombok equals/hashCode issues on entities |

---

## 13. Итоговая файловая структура

```
src/main/java/org/example/personalfinance/
├── PersonalFinanceApplication.java
├── config/
│   ├── SecurityConfig.java
│   ├── JpaConfig.java
│   └── LiquibaseConfig.java
├── user/
│   ├── entity/User.java
│   ├── repository/UserRepository.java
│   ├── service/UserService.java
│   └── controller/AuthController.java
├── account/
│   ├── entity/Account.java
│   ├── repository/AccountRepository.java
│   ├── service/AccountService.java
│   └── controller/AccountController.java
├── category/
│   ├── entity/Category.java
│   ├── repository/CategoryRepository.java
│   ├── service/CategoryService.java
│   └── controller/CategoryController.java
├── operation/
│   ├── entity/Operation.java
│   ├── repository/OperationRepository.java
│   ├── service/OperationService.java
│   └── controller/OperationController.java
├── importcsv/
│   ├── entity/ImportBatch.java
│   ├── repository/ImportBatchRepository.java
│   ├── parser/CsvParser.java
│   ├── service/ImportService.java
│   └── controller/ImportController.java
├── transfer/
│   ├── entity/TransferGroup.java
│   ├── repository/TransferGroupRepository.java
│   └── service/TransferMatcher.java
├── budget/
│   ├── entity/Budget.java
│   ├── repository/BudgetRepository.java
│   ├── service/BudgetService.java
│   └── controller/BudgetController.java
└── report/
    ├── service/MonthlyReportService.java
    └── controller/ReportController.java

src/main/resources/
├── application.yml
├── db/changelog/
│   ├── db.changelog-master.yaml
│   ├── 001-create-users-table.yaml
│   ├── 002-create-accounts-table.yaml
│   ├── 003-create-categories-table.yaml
│   ├── 004-create-import-batches-table.yaml
│   ├── 005-create-transfer-groups-table.yaml
│   ├── 006-create-operations-table.yaml
│   └── 007-create-budgets-table.yaml
└── templates/
    ├── layout.html
    ├── index.html
    ├── accounts/
    ├── categories/
    ├── operations/
    ├── import.html
    ├── budgets/
    └── report/

src/test/java/org/example/personalfinance/
├── importcsv/ImportServiceTest.java
├── transfer/TransferMatcherTest.java
├── report/MonthlyReportServiceTest.java
├── budget/BudgetServiceTest.java
└── security/UserIsolationIT.java
```
