package org.example.personalfinance.importcsv;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.example.personalfinance.importcsv.service.DayLock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Проверяет сериализацию импорта дня (SPEC 4.6.5): {@link DayLock} захватывает
 * транзакционный advisory-lock PostgreSQL на пару {@code (счёт, день)}, причём
 * ключ детерминирован — одинаковый для одной пары и разный для разных пар.
 */
class DayLockTest {

    private EntityManager entityManager;
    private Query query;
    private DayLock dayLock;

    @BeforeEach
    void setUp() {
        entityManager = Mockito.mock(EntityManager.class);
        query = Mockito.mock(Query.class);
        Mockito.when(entityManager.createNativeQuery(Mockito.anyString())).thenReturn(query);
        Mockito.when(query.setParameter(Mockito.anyString(), Mockito.any())).thenReturn(query);
        Mockito.when(query.getResultList()).thenReturn(List.of());

        dayLock = new DayLock();
        ReflectionTestUtils.setField(dayLock, "entityManager", entityManager);
    }

    @Test
    void acquiresAdvisoryXactLockForAccountAndDay() {
        dayLock.lock(10L, LocalDate.of(2026, 6, 1));

        Mockito.verify(entityManager).createNativeQuery("SELECT pg_advisory_xact_lock(:key)");
        ArgumentCaptor<Object> keyCaptor = ArgumentCaptor.forClass(Object.class);
        Mockito.verify(query).setParameter(Mockito.eq("key"), keyCaptor.capture());
        assertThat(keyCaptor.getValue()).isInstanceOf(Long.class);
        Mockito.verify(query).getResultList();
    }

    @Test
    void lockKeyIsDeterministicForSameAccountAndDay() {
        dayLock.lock(10L, LocalDate.of(2026, 6, 1));
        dayLock.lock(10L, LocalDate.of(2026, 6, 1));

        List<Object> keys = capturedKeys(2);
        assertThat(keys.get(0)).isEqualTo(keys.get(1));
    }

    @Test
    void lockKeyDiffersForDifferentDayOrAccount() {
        dayLock.lock(10L, LocalDate.of(2026, 6, 1));
        dayLock.lock(10L, LocalDate.of(2026, 6, 2));
        dayLock.lock(11L, LocalDate.of(2026, 6, 1));

        List<Object> keys = capturedKeys(3);
        assertThat(keys).doesNotHaveDuplicates();
    }

    @SuppressWarnings("unchecked")
    private List<Object> capturedKeys(int expectedCalls) {
        ArgumentCaptor<Object> keyCaptor = ArgumentCaptor.forClass(Object.class);
        Mockito.verify(query, Mockito.times(expectedCalls))
                .setParameter(Mockito.eq("key"), keyCaptor.capture());
        return keyCaptor.getAllValues();
    }
}
