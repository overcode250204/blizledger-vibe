package com.overcode250204.common.aspect;

import com.overcode250204.common.annotation.IdempotentInbox;
import com.overcode250204.common.event.InboxEventIdResolver;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class IdempotentInboxAspectTest {
    private final EntityManager entityManager = mock(EntityManager.class);
    private final Query query = mock(Query.class);
    private final ProceedingJoinPoint joinPoint = mock(ProceedingJoinPoint.class);
    private final MethodSignature signature = mock(MethodSignature.class);
    private final DirectTransactionTemplate transactionTemplate = new DirectTransactionTemplate();
    private IdempotentInboxAspect aspect;
    private IdempotentInbox annotation;

    @BeforeEach
    void setUp() throws Exception {
        aspect = new IdempotentInboxAspect(entityManager,
                new InboxEventIdResolver(new ObjectMapper()), transactionTemplate);
        Method consumer = ConsumerFixture.class.getMethod("consume", String.class);
        annotation = consumer.getAnnotation(IdempotentInbox.class);
        when(joinPoint.getSignature()).thenReturn(signature);
        when(signature.getParameterNames()).thenReturn(new String[] { "message" });
        when(joinPoint.getArgs()).thenReturn(new Object[] { "{\"eventId\":\"evt-1\"}" });
        when(query.setParameter(anyInt(), any())).thenReturn(query);
        when(entityManager.createNativeQuery(org.mockito.ArgumentMatchers.anyString())).thenReturn(query);
    }

    @Test
    void runsListenerAndRecordsInboxEventInSameTransaction() throws Throwable {
        when(query.getSingleResult()).thenReturn(0L);
        when(joinPoint.proceed()).thenReturn("processed");

        Object result = aspect.enforceIdempotency(joinPoint, annotation);

        assertEquals("processed", result);
        assertEquals(1, transactionTemplate.calls);
        verify(joinPoint).proceed();
        verify(entityManager).createNativeQuery(contains("INSERT INTO inbox_event"));
        verify(query).executeUpdate();
    }

    @Test
    void skipsDuplicateEventWithoutCallingListener() throws Throwable {
        when(query.getSingleResult()).thenReturn(1L);

        Object result = aspect.enforceIdempotency(joinPoint, annotation);

        assertEquals(null, result);
        verify(joinPoint, never()).proceed();
        verify(entityManager, never()).createNativeQuery(contains("INSERT INTO"));
    }

    @Test
    void doesNotRecordFailedListenerSoKafkaCanRetry() throws Throwable {
        when(query.getSingleResult()).thenReturn(0L);
        when(joinPoint.proceed()).thenThrow(new IllegalStateException("temporary failure"));

        assertThrows(IllegalStateException.class, () -> aspect.enforceIdempotency(joinPoint, annotation));

        verify(entityManager, never()).createNativeQuery(contains("INSERT INTO"));
        verify(query, never()).executeUpdate();
    }

    public static class ConsumerFixture {
        @IdempotentInbox(eventIdSpel = "#p0", eventType = "test.event")
        public void consume(String message) { }
    }

    private static final class DirectTransactionTemplate extends TransactionTemplate {
        private int calls;

        @Override
        public <T> T execute(TransactionCallback<T> action) {
            calls++;
            return action.doInTransaction(mock(TransactionStatus.class));
        }
    }
}
