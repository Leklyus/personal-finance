# syntax=docker/dockerfile:1

# ============================
# Runtime-образ (Temurin 25 JRE)
# ============================
FROM eclipse-temurin:21-jre-alpine

WORKDIR /app

# Создаём непривилегированного пользователя
RUN addgroup -S appgroup && adduser -S appuser -G appgroup

# Копируем готовый JAR-файл (собранный локально через mvn package)
COPY target/*.jar app.jar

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
