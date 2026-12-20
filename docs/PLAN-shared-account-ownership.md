# План доработки: совместное владение счётом

> **Статус:** реализовано (миграции 017–020, код, тесты; `mvn test` и `mvn verify` зелёные).
> **Дата фиксации:** 2026-12-20.
> **Область:** счета, изоляция данных, импорт, переводы, отчёт, бюджет.
> **Не трогается:** `docs/SPEC.md` и `docs/ARCHITECTURE.md` (источник истины по
> текущему поведению). Их правки — отдельным шагом, с явного разрешения (AGENTS §8, §9.4).

## 1. Цель и суть изменения

Сейчас владение счётом — это ровно один пользователь: `accounts.user_id` (NOT NULL),
и вся изоляция строится на фильтре `user_id` в операциях (`operations.user_id`),
счетах, переводах, отчётах и бюджетах.

Требуется перейти к модели **совместного владения счётом**: у счёта может быть
несколько владельцев (по требованию — двое). Видимость данных определяется **не**
`user_id` операции, а **владением счётом**:

- оба владельца видят операции счёта и историю импортов по нему;
- оба могут импортировать в него выписки;
- личные счета других пользователей по-прежнему невидимы.

Ключевой принцип: **операция принадлежит счёту, а доступ к операции = доступ к её
счёту**. `operations.user_id` перестаёт быть основой изоляции (иначе вторая сторона
не увидит операции, импортированные первым владельцем).

## 2. Модель данных

### 2.1. Новая таблица `account_owners` (единственный источник правды по владению)

```
account_owners
  account_id  BIGINT NOT NULL FK -> accounts(id)
  user_id     BIGINT NOT NULL FK -> users(id)
  created_at  TIMESTAMP NOT NULL
  PRIMARY KEY (account_id, user_id)
  INDEX (user_id)
```

### 2.2. Изменения существующих таблиц

| Таблица | Изменение | Зачем |
| :--- | :--- | :--- |
| `accounts` | удалить `user_id` и `UNIQUE (user_id, name)` после переноса в `account_owners` | у счёта больше нет единственного владельца |
| `operations` | `user_id` больше не используется для изоляции; удаляется (импортёр выводится из `import_batches.user_id`) | устранить двусмысленность «чей это доход/расход» |
| `transfer_groups` | `user_id` остаётся как «создано пользователем» (аудит), но **не** используется для доступа | группа перевода принадлежит счетам, а не пользователю |

Сохраняются как есть (личные сущности): `categories.user_id`, `budgets.user_id`,
`import_batches.user_id`.

### 2.3. Миграции Liquibase (по одному логическому изменению на changeset)

- `017-create-account-owners.yaml` — создание `account_owners` + PK/FK/индекс.
- `018-backfill-account-owners.yaml` — `INSERT INTO account_owners(account_id, user_id, created_at) SELECT id, user_id, now() FROM accounts;`
  — **данные сохраняются**: каждый существующий счёт получает владельца.
- `019-drop-accounts-user-id.yaml` — drop `uq_accounts_user_name`, затем `accounts.user_id`.
- `020-drop-operations-user-id.yaml` — drop `operations.user_id`.

Порядок безопасен для чистой БД: seed `009` вставляет `accounts.user_id` и
`operations.user_id` **до** 019/020, поэтому продолжит работать. Каждый файл
добавляется в `db.changelog-master.yaml` через `include`.

## 3. Изменения в коде (по модулям)

### 3.1. account

- **NEW** `account/entity/AccountOwner.java` — JPA-сущность (`@IdClass`/`@EmbeddedId`
  для составного ключа).
- **NEW** `account/repository/AccountOwnerRepository.java` — `findByUserId`,
  `existsByAccountIdAndUserId`, `countByAccountId`, `findByAccountId`.
- `account/entity/Account.java` — убрать `userId`.
- `account/repository/AccountRepository.java` — переписать все методы на владение
  через `account_owners`:
  - `findByUserIdOrderByCreatedAtDesc` → join `AccountOwner`;
  - `findWithBalanceByUserId` — сумма операций по доступным счетам;
  - `findByIdAndUserId` / `existsByIdAndUserId` → `findByIdAndOwner` / `existsByIdAndOwner`;
  - `existsByUserIdAndName` → проверка имени среди доступных счётов.
- `account/service/AccountService.java`:
  - `create` — создавать счёт **и** строку `account_owners` (в одной транзакции);
  - `share(accountId, ownerUserId, targetEmail)` — добавить второго владельца
    (ограничение «не больше 2», нельзя делиться с самим собой, только владелец может делиться);
  - `unshare(...)`, `isOwner(accountId, userId)`, `findAccessibleAccounts(userId)`;
  - проверка уникальности имени — на уровне сервиса по доступным счетам (DB-констрейнт
    на `(user_id, name)` невозможен).
- `account/controller/AccountController.java` — эндпоинты шеринга:
  `POST /accounts/{id}/owners`, `POST /accounts/{id}/owners/{userId}/remove`;
  список счётов с владельцами.
- `templates/accounts/list.html` — колонка «Владельцы» + форма «Поделиться (email)».

### 3.2. operation

- `operation/repository/OperationRepository.java` — заменить все `o.userId = :userId`
  на доступ к счёту, например:
  `o.account.id IN (SELECT ao.accountId FROM AccountOwner ao WHERE ao.userId = :userId)`.
  Затронуты: `findByUserIdAndAccountId…`, `findByUserIdOrderBy…`,
  `findByUserIdAndOperationDateBetween…`, `sumIncome`, `sumExpense`,
  `sumExpenseByCategory`, `findByAccountAndDate`, `breakdownByCategory`,
  `findTransferCandidates`, `findUnassignedForTransfer`.
- `operation/service/OperationService.java` — `findByIdAndUser` и
  `updateCategoryAndDescription` проверяют владение **счётом** операции, а не
  `operation.userId`.

### 3.3. importcsv

- `importcsv/service/ImportService.java` — `accountRepository.findByIdAndUserId` →
  `findByIdAndOwner`; импортёр остаётся в `import_batch.user_id`.
- `importcsv/controller/ImportController.java` — список доступных счетов
  (`findAccessibleAccounts`).

### 3.4. transfer

- `transfer/service/TransferMatcher.java`:
  - кандидаты — операции по **доступным пользователю** счетам (обе половины на разных счетах);
  - `breakTransfer` — проверять доступ к счёту операции (а не `operation.userId`);
  - `findByUserIdAndTransferGroupId` → `findByTransferGroupId` с проверкой доступа к счетам группы.

### 3.5. report / budget

- `report/service/MonthlyReportService.java` и `budget/service/BudgetService.java` —
  за счёт переписанных запросов репозитория автоматически считают по доступным счетам
  (свой + общие). Инвариант сохраняется: в отчёт и бюджет не попадают `TRANSFER`.

### 3.6. api / ui

- `api/controller/ReferenceApiController.java` (`/api/accounts`) — доступные счета.
- `api/dto/ApiDtos.java` — при необходимости добавить владельцев в `AccountDto`.
- `templates/operations/list.html`, `templates/import.html` — берут список счетов из
  сервиса (изменения минимальны).

## 4. Затрагиваемые границы (AGENTS §8)

- Ручное создание операций, откат импорта, мультивалютность, окно переводов, алгоритм
  слияния дня — **не меняются**.
- Изоляция переосмысливается: доступ = владение счётом (личные счета по-прежнему приватны).
- `docs/SPEC.md` / `docs/ARCHITECTURE.md` — правки только с явного разрешения.

## 5. Решения по открытым вопросам (подтверждены)

| № | Вопрос | Решение |
| :--- | :--- | :--- |
| 1 | Категории общего счёта | **Вариант (а):** общая операция размечается один раз любым владельцем; бюджеты матчатся только по своим категориям (ограничение документируется). Категории остаются личными. |
| 2 | Отчёты по общему счёту | Операции общего счёта попадают в отчёты **обоих** владельцев (дублирование одного расхода в двух личных отчётах) — это ожидаемо. |
| 3 | Разрыв перевода | Разрешать **только владельцу всех счетов группы** (в т.ч. если одна половина на личном счёте A, а вторая — на общем счёте, B без доступа к личному счёту A разорвать пару не может). |
| 4 | `operations.user_id` | **Удаляем** (чисто, несмотря на правки в тестах). |
| 5 | Лимит владельцев | **Не более 2**, проверка на уровне сервиса. |
| 6 | Имя счёта | Снимаем `UNIQUE (user_id, name)`; уникальность — «в рамках доступных пользователю счетов» на уровне сервиса. |

## 6. Тесты

Правило: `*Test` — юнит (Surefire), `*IT` — интеграционные (Failsafe, Testcontainers).

| Файл | Что проверяет |
| :--- | :--- |
| `security/UserIsolationServiceTest.java` | обновить моки под новые конструкторы; доступ по владению счётом |
| `security/UserIsolationIT.java` | личный счёт B невидим для A; общий счёт виден обоим |
| **NEW** `account/AccountSharingIT.java` | A делится счётом с B → B видит операции и импортирует; снятие владельца убирает доступ; лимит 2 владельца |
| `importcsv/ImportTransferIT.java` | перевод между общим и личным счётом; повторный импорт вторым владельцем; сохранность данных |
| `transfer/TransferMatcherTest.java` | кандидаты по доступным счетам; разрыв перевода вторым владельцем запрещён, если у него нет доступа ко всем счетам группы |
| `report/MonthlyReportIT.java`, `budget/BudgetServiceTest.java` | учёт операций общего счёта |
| **NEW** миграционный тест | backfill `account_owners` сохраняет существующие счета/операции |

Coverage-гейт JaCoCo (`importcsv.service`, `importcsv.parser`, `transfer.service`,
≥80% строк) должен остаться зелёным. Definition of Done (AGENTS §7.4): `mvn test` и
`mvn verify` зелёные; тест падает без правки и проходит с ней.

## 7. Порядок работ

1. Миграции 017–020 + новые entity/repository (сохранение данных проверяется
   миграционным тестом).
2. Переписывание запросов на владение (`AccountRepository`, `OperationRepository`).
3. Сервисы: `AccountService` (шеринг), `ImportService`, `OperationService`,
   `TransferMatcher`, `BudgetService`.
4. Контроллеры/шаблоны (шеринг, списки счетов).
5. Тесты (обновление + новые IT).
6. По разрешению — правки `docs/SPEC.md` (§3, §4.1, §4.3, §4.5, §4.7, §6) и
   `docs/ARCHITECTURE.md` (§3, §4, §5) — по механизму из §8.

## 8. Работа с документацией: актуальные SPEC/ARCH + отдельная история

**Принцип.** `docs/SPEC.md` и `docs/ARCHITECTURE.md` всегда содержат **только
актуальные** требования (без «было/стало» и без архивных разделов). История изменений
хранится в отдельном дереве `docs/history/`.

### Структура

```
docs/
  SPEC.md                       -- актуальные требования (без истории)
  ARCHITECTURE.md               -- актуальная архитектура (без истории)
  history/
    README.md                   -- индекс версий (append-only)
    changes/
      YYYY-MM-DD-<тема>.md      -- дельта одного изменения: дословные «было → стало»
    snapshots/
      SPEC-vX.Y.md              -- замороженный полный снимок (на релизных версиях)
      ARCHITECTURE-vX.Y.md
```

### Правила

1. **Актуальные документы — единственный источник истины по текущему поведению.**
   В шапке `SPEC.md` / `ARCHITECTURE.md` — только строка версии и ссылка на
   `docs/history/README.md`.
2. **Каждое изменение требований** сопровождается новым файлом в `history/changes/`
   (имя `YYYY-MM-DD-<тема>.md`) и строкой в индексе `history/README.md`.
   Прежние формулировки приводятся в нём **дословно**.
3. **Снимки** (`history/snapshots/`) — полные копии SPEC/ARCH на релизных версиях,
   а не на каждый коммит.
4. **Append-only:** индекс и файлы истории только дополняются; старые записи не
   редактируются.

### Каркас, созданный для версии 2.0

- `docs/history/README.md` — индекс (строки v1.0 и v2.0).
- `docs/history/changes/2026-12-20-shared-account-ownership.md` — дельта по этому плану.
- `docs/history/snapshots/SPEC-v1.0.md`, `docs/history/snapshots/ARCHITECTURE-v1.0.md`
  — снимки «до» (текущее состояние, verbatim).

### Что меняется в актуальных документах (шаг 6, после реализации)

| Документ | Раздел | Действие |
| :--- | :--- | :--- |
| SPEC.md | шапка | +строка версии + ссылка на `history/README.md` |
| SPEC.md | §3 Глоссарий | термины «владелец счёта», «общий счёт» |
| SPEC.md | §4.1 | доступ = владение счётом; `operations.user_id` удалён |
| SPEC.md | §4.3 | несколько владельцев, `account_owners`, шеринг, снятие `UNIQUE(user_id,name)` |
| SPEC.md | §4.5 | операция принадлежит счёту |
| SPEC.md | §4.7 | разрыв — только владельцу всех счетов группы |
| SPEC.md | §6 | `account_owners`; убрать `accounts.user_id`/`operations.user_id` |
| SPEC.md | §9 | эндпоинты `/accounts/{id}/owners…` |
| SPEC.md | §11 | критерии про шеринг и сохранность данных |
| SPEC.md | §12 | строки 9–14 из §5 плана |
| ARCHITECTURE.md | §1, §3, §4, §5 | актуализация изоляции/владения |
| ARCHITECTURE.md | шапка | +строка версии + ссылка на `history/README.md` |

## 9. Проверка сохранности данных (обязательное условие задачи)

Данные, уже внесённые пользователями, должны сохраниться. Гарантия обеспечивается:

- `018-backfill-account-owners.yaml` переносит существующего владельца каждого счёта
  в `account_owners` **до** удаления `accounts.user_id`;
- операции не переписываются: их доступность после миграции определяется счётом,
  который уже был привязан;
- миграционный тест проверяет, что после применения changelog каждый ранее созданный
  счёт имеет владельца, а операции остаются видимыми своему владельцу.
