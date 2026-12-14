package com.overcode250204.common.aspect;

import com.overcode250204.common.annotation.IdempotentInbox;
import com.overcode250204.common.event.InboxEventIdResolver;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.util.regex.Pattern;

@Aspect
@Slf4j
@RequiredArgsConstructor
@Order(Ordered.LOWEST_PRECEDENCE - 10)
public class IdempotentInboxAspect {
    private static final Pattern SAFE_TABLE_NAME = Pattern.compile("[a-z][a-z0-9_]{0,62}");
    private final EntityManager entityManager;
    private final InboxEventIdResolver eventIdResolver;
    private final TransactionTemplate transactionTemplate;
    private final ExpressionParser parser = new SpelExpressionParser();

    @Around("@annotation(idempotentInbox)")
    public Object enforceIdempotency(ProceedingJoinPoint joinPoint, IdempotentInbox idempotentInbox) {
        String eventId = resolveEventId(joinPoint, idempotentInbox);
        String eventType = idempotentInbox.eventType();
        String tableName = validateTableName(idempotentInbox.inboxTable());

        return transactionTemplate.execute(status -> {
            Number count = (Number) entityManager
                    .createNativeQuery("SELECT COUNT(*) FROM " + tableName + " WHERE event_id = ?")
                    .setParameter(1, eventId)
                    .getSingleResult();
            if (count.longValue() > 0) {
                log.warn("[Inbox] Duplicate event skipped | eventId={} eventType={}", eventId, eventType);
                return null;
            }

            Object result = proceed(joinPoint);
            entityManager.createNativeQuery("INSERT INTO " + tableName
                            + " (event_id, event_type, processed_at) VALUES (?, ?, ?)")
                    .setParameter(1, eventId)
                    .setParameter(2, eventType)
                    .setParameter(3, OffsetDateTime.now())
                    .executeUpdate();
            log.debug("[Inbox] Event processed | eventId={} eventType={}", eventId, eventType);
            return result;
        });
    }

    String resolveEventId(ProceedingJoinPoint joinPoint, IdempotentInbox annotation) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        String[] parameterNames = signature.getParameterNames();
        Object[] arguments = joinPoint.getArgs();
        StandardEvaluationContext context = new StandardEvaluationContext();
        for (int index = 0; index < arguments.length; index++) {
            context.setVariable("p" + index, arguments[index]);
            context.setVariable("a" + index, arguments[index]);
            if (parameterNames != null && index < parameterNames.length) {
                context.setVariable(parameterNames[index], arguments[index]);
            }
        }
        Object payload = parser.parseExpression(annotation.eventIdSpel()).getValue(context);
        return eventIdResolver.resolve(payload);
    }

    private static String validateTableName(String tableName) {
        if (tableName == null || !SAFE_TABLE_NAME.matcher(tableName).matches()) {
            throw new IllegalArgumentException("Inbox table name is invalid");
        }
        return tableName;
    }

    private static Object proceed(ProceedingJoinPoint joinPoint) {
        try {
            return joinPoint.proceed();
        } catch (RuntimeException | Error exception) {
            throw exception;
        } catch (Throwable exception) {
            throw new IllegalStateException("Kafka consumer failed", exception);
        }
    }
}
