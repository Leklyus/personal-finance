# ============================
# Docker — Личные финансы
# ============================

## Структура

```
.
├── Dockerfile              # Runtime-образ (Temurin 25 JRE)
├── docker-compose.yml      # Запуск: PostgreSQL + Backend
├── .dockerignore           # Исключение файлов из build-контекста
├── DOCKER.md               # Полная документация
└── src/main/resources/
    └── application.yml     # Конфиг с профилем "docker"
```

## Быстрый старт

### 1. Собрать JAR локально

```bash
# Собрать проект (без тестов для скорости)
mvn package -DskipTests

# Или через IDE: Maven → Lifecycle → package
```

После сборки файл появится в `target/personal-finance-1.0-SNAPSHOT.jar`.

### 2. Запустить Docker-стек

```bash
# Запустить PostgreSQL + Backend (без сборки, JAR готов)
docker compose up -d
```

Это запустит:
- **PostgreSQL 16** — база данных `finance_db`
- **Backend** — Spring Boot на порту `8080`

### 3. Проверка

```bash
# Статус контейнеров
docker compose ps

# Логи backend
docker compose logs -f backend

# Логи postgres
docker compose logs -f postgres
```

### 4. Остановка и запуск

```bash
# Остановить контейнеры (данные БД сохраняются в volumes)
docker compose stop

# Запустить остановленные контейнеры
docker compose start

# Перезапустить
docker compose restart
```

**`docker compose down`** — удаляет контейнеры и сети (данные БД сохраняются в volumes). Используйте только при необходимости полной очистки.

```bash
# Удалить контейнеры и сети (volumes сохраняются)
docker compose down

# Удалить всё включая volumes (данные БД удалятся!)
docker compose down -v
```

## Переменные окружения

| Переменная | По умолчанию | Описание |
|---|---|---|
| `DB_USER` | `finance` | Имя пользователя БД |
| `DB_PASS` | `finance123` | Пароль пользователя БД |

Пример с кастомными credentials:

```bash
DB_USER=admin DB_PASS=secret123 docker compose up -d
```

Или через `.env` файл в корне проекта:

```env
DB_USER=finance
DB_PASS=finance123
```

## Профили Spring Boot

### `docker` — для контейнера

```yaml
spring:
  config:
    activate:
      on-profile: docker
  datasource:
    url: jdbc:postgresql://postgres:5432/finance_db
  thymeleaf:
    cache: true  # кэш включён в production
```

### `default` — для локальной разработки

```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/finance_db
  thymeleaf:
    cache: false  # кэш выключен для разработки
```

## Архитектура Docker

```
┌─────────────────────────────────────────┐
│  docker compose up -d                   │
├─────────────────────────────────────────┤
│                                         │
│  finance-network (bridge)               │
│  ┌──────────────┐    ┌───────────────┐  │
│  │  backend     │───▶│   postgres    │  │
│  │  :8080       │    │  :5432        │  │
│  │  Temurin 25  │    │  Alpine       │  │
│  └──────────────┘    └───────────────┘  │
│       ▲                    │            │
│       │            postgres_data (vol)  │
└───────┼─────────────────────────────────┘
        │
  localhost:8080  ← UI
  localhost:8080/swagger-ui.html  ← Swagger UI (документация API)
  localhost:5432  ← БД
```

**Важно:** Сборка Maven идёт локально (на вашем JDK), Docker запускает только runtime-образ с Temurin 25 JRE.

## Запуск без Docker Compose

### Только PostgreSQL

```bash
docker run -d \
  --name finance-postgres \
  -e POSTGRES_DB=finance_db \
  -e POSTGRES_USER=finance \
  -e POSTGRES_PASSWORD=finance123 \
  -p 5432:5432 \
  -v postgres_data:/var/lib/postgresql/data \
  postgres:16-alpine
```

### Только Backend (с готовым JAR)

```bash
docker run -d \
  --name finance-backend \
  --network host \
  -e SPRING_PROFILES_ACTIVE=docker \
  -e SPRING_DATASOURCE_URL=jdbc:postgresql://host.docker.internal:5432/finance_db \
  -e SPRING_DATASOURCE_USERNAME=finance \
  -e SPRING_DATASOURCE_PASSWORD=finance123 \
  -v $(pwd)/target/personal-finance-1.0-SNAPSHOT.jar:/app.jar \
  eclipse-temurin:25-jre-alpine \
  java -jar -Xmx512m /app.jar
```

## Troubleshooting

### Приложение не запускается

```bash
# Проверить логи backend
docker compose logs backend

# Пересобрать JAR локально
mvn package -DskipTests

# Перезапустить
docker compose up -d
```

### Проблемы с Liquibase

```bash
# Проверить применение миграций
docker compose logs backend | grep -i liquibase

# Сбросить БД (удалит все данные!)
docker compose down -v
docker compose up -d
```

### Порт 8080 занят

```bash
# Изменить порт в docker-compose.yml
ports:
  - "8081:8080"
```

### JAR не найден

```bash
# Убедиться, что JAR собран
ls -la target/*.jar

# Если нет — собрать
mvn package -DskipTests
```

## Сравнение подходов

| Подход | Когда использовать | Скорость |
|---|---|---|
| `docker compose up -d` | Готовый JAR, обычный запуск | ~10 сек |
| `mvn package && docker compose up -d` | Полный цикл разработки | ~15 сек |

## Команды управления

| Команда | Контейнеры | Сети | Volumes (БД) |
|---|---|---|---|
| `docker compose up -d` | Создаёт и запускает | Создаёт | Создаёт (если нет) |
| `docker compose start` | Запускает | Сохраняет | Сохраняет |
| `docker compose stop` | Останавливает | Сохраняет | Сохраняет |
| `docker compose restart` | Перезапускает | Сохраняет | Сохраняет |
| `docker compose down` | Удаляет | Удаляет | Сохраняет |
| `docker compose down -v` | Удаляет | Удаляет | **Удаляет** |

**Рекомендация:** для повседневной работы используйте `stop` / `start` — контейнеры и данные сохраняются.

## Как сохраняются данные

Данные БД хранятся в Docker volume `postgres_data`. Она создаётся один раз и живёт независимо от контейнеров:

```bash
# Проверить объём volume
docker volume ls | grep postgres_data

# Посмотреть содержимое volume
docker run --rm -v postgres_data:/data -w /data alpine ls -la /data

# Создать бэкап БД
docker compose exec postgres pg_dump -U finance finance_db > backup.sql

# Восстановить из бэкапа
docker compose exec -T postgres psql -U finance finance_db < backup.sql
```

## Команды управления

| Команда | Контейнеры | Сети | Volumes (БД) |
|---|---|---|---|
| `docker compose up -d` | Создаёт и запускает | Создаёт | Создаёт (если нет) |
| `docker compose start` | Запускает | Сохраняет | Сохраняет |
| `docker compose stop` | Останавливает | Сохраняет | Сохраняет |
| `docker compose restart` | Перезапускает | Сохраняет | Сохраняет |
| `docker compose down` | Удаляет | Удаляет | Сохраняет |
| `docker compose down -v` | Удаляет | Удаляет | **Удаляет** |

**Рекомендация:** для повседневной работы используйте `stop` / `start` — контейнеры и данные сохраняются.

## Как сохраняются данные

Данные БД хранятся в Docker volume `postgres_data`. Она создаётся один раз и живёт независимо от контейнеров:

```bash
# Проверить объём volume
docker volume ls | grep postgres_data

# Посмотреть содержимое volume
docker run --rm -v postgres_data:/data -w /data alpine ls -la /data

# Создать бэкап БД
docker compose exec postgres pg_dump -U finance finance_db > backup.sql

# Восстановить из бэкапа
docker compose exec -T postgres psql -U finance finance_db < backup.sql
```

## CI/CD — полная автоматизация

```yaml
# .github/workflows/build.yml (пример)
name: Build and Deploy
on:
  push:
    branches: [main]
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      
      - name: Set up JDK 25
        uses: actions/setup-java@v4
        with:
          java-version: '25'
          distribution: 'temurin'
      
      - name: Build with Maven
        run: mvn package -DskipTests
      
      - name: Build Docker image
        run: docker build -t personal-finance:latest .
      
      - name: Run Docker Compose
        run: docker compose up -d
```
