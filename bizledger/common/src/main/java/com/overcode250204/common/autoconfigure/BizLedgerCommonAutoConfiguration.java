package com.overcode250204.common.autoconfigure;

import com.overcode250204.common.aspect.AuditLogAspect;
import com.overcode250204.common.web.GlobalExceptionHandler;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Import;

@AutoConfiguration
@Import({GlobalExceptionHandler.class, AuditLogAspect.class})
public class BizLedgerCommonAutoConfiguration {
}
