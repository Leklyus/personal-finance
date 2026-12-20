package org.example.personalfinance.importcsv.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * Сериализация параллельных импортов по паре {@code (счёт, день)}.
 *
 * <p>Слияние дня не идемпотентно к параллельным импортам одного и того же
 * {@code (счёт, день)}: два импорта могут оба вычислить дельту и задвоить операции
 * (SPEC 4.6.5, «Конкурентность»). Чтобы этого избежать, импорт перед чтением
 * существующих операций дня захватывает транзакционный advisory-lock PostgreSQL
 * на пару {@code (счёт, день)}.
 *
 * <p>Блокировка {@code pg_advisory_xact_lock} удерживается до конца транзакции
 * импорта и снимается автоматически при commit/rollback. Вызов обязан выполняться
 * внутри активной транзакции (метод {@code ImportService.importCsv} помечен
 * {@code @Transactional}).
 */
@Component
public class DayLock {

    @PersistenceContext
    private EntityManager entityManager;

    /**
     * Захватывает advisory-lock для пары {@code (accountId, date)}, блокируя
     * параллельные импорты того же дня того же счёта до завершения их транзакций.
     *
     * <p>Ключ вычисляется детерминированно из {@code accountId} и номера дня,
     * поэтому все экземпляры приложения используют один и тот же ключ. Возможные
     * коллизии ключей для разных пар лишь приводят к избыточной сериализации и
     * корректность не нарушают.
     */
    public void lock(Long accountId, LocalDate date) {
        long lockKey = (accountId << 20) | (date.toEpochDay() & 0xFFFFFL);
        entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(:key)")
                .setParameter("key", lockKey)
                .getResultList();
    }
}
