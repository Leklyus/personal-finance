# syntax=docker/dockerfile:1

# ============================
# Stage 1: Сборка (Maven + JDK 21)
# ============================
FROM maven:3.9-eclipse-temurin-21-alpine AS build

WORKDIR /app

# Сначала копируем только pom.xml — слой кэшируется,
# пока не изменились зависимости
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B dependency:go-offline

# Теперь исходники и сборка
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B clean package -DskipTests

# ============================
# Stage 2: Runtime (Temurin 21 JRE)
# ============================
FROM eclipse-temurin:21-jre-alpine

WORKDIR /app

# Создаём непривилегированного пользователя
RUN addgroup -S appgroup && adduser -S appuser -G appgroup

# Копируем собранный JAR из stage сборки
COPY --from=build /app/target/*.jar app.jar

# Меняем владельца
RUN chown -R appuser:appgroup /app

USER appuser

# Открываем порт
EXPOSE 8080

# Параметры
ENV SPRING_PROFILES_ACTIVE=docker
ENV TZ=Europe/Moscow

# Запуск
ENTRYPOINT ["java", \
    "-jar", \
    "-Xmx512m", \
    "-Xms256m", \
    "app.jar"]
