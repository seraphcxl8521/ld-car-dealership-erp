package com.ld.cardealer.infra.audit;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;

@Aspect
@Component
public class AuditAspect {

    private final AuditService auditService;

    public AuditAspect(AuditService auditService) {
        this.auditService = auditService;
    }

    @Around("@annotation(auditLog)")
    public Object around(ProceedingJoinPoint joinPoint, AuditLog auditLog) throws Throwable {
        try {
            Object result = joinPoint.proceed();
            auditService.record("WRITE", auditLog.action(), auditLog.targetType(), null,
                    null, null, auditLog.summary(), "SUCCESS");
            return result;
        } catch (Throwable ex) {
            auditService.recordRequiresNew("WRITE", auditLog.action(), auditLog.targetType(), null,
                    null, null, auditLog.summary(), "FAIL");
            throw ex;
        }
    }
}
