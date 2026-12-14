package com.overcode250204.common.autoconfigure;

import com.overcode250204.common.aspect.IdempotentInboxAspect;
import com.overcode250204.common.event.InboxEventIdResolver;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

@AutoConfiguration
@ConditionalOnClass(name = "jakarta.persistence.EntityManager")
@Import(IdempotentInboxAspect.class)
public class JpaInboxAutoConfiguration {
    @Bean
    InboxEventIdResolver inboxEventIdResolver(ObjectMapper objectMapper) {
        return new InboxEventIdResolver(objectMapper);
    }
}
