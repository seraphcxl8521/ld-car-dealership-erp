package com.ld.cardealer.infra.period;

import com.ld.cardealer.common.BizException;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.stereotype.Component;
import com.ld.cardealer.infra.tenant.TenantContext;

import java.lang.reflect.Method;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Aspect
@Component
public class PeriodGuardAspect {

    private static final ExpressionParser PARSER = new SpelExpressionParser();

    private final ObjectProvider<PeriodPolicy> policyProvider;

    public PeriodGuardAspect(ObjectProvider<PeriodPolicy> policyProvider) {
        this.policyProvider = policyProvider;
    }

    @Around("@annotation(com.ld.cardealer.infra.period.PeriodGuard)")
    public Object guard(ProceedingJoinPoint joinPoint) throws Throwable {
        PeriodGuard guard = ((MethodSignature) joinPoint.getSignature())
                .getMethod().getAnnotation(PeriodGuard.class);
        List<PeriodContext.Target> targets = resolveTargets(guard, joinPoint);
        if (targets.isEmpty() && guard.targets().isBlank()
                && guard.storeId().isBlank() && guard.accountingPeriod().isBlank()) {
            targets.add(new PeriodContext.Target(TenantContext.storeId(), YearMonth.now().toString()));
        }
        if (targets.isEmpty()) {
            throw BizException.conflict("Accounting period is required for this write action");
        }
        PeriodPolicy policy = policyProvider.getIfAvailable();
        if (policy == null) {
            throw BizException.conflict("Accounting period policy is unavailable");
        }
        String currentPeriod = YearMonth.now().toString();
        Set<String> checked = new HashSet<>();
        for (PeriodContext.Target target : targets) {
            String period = target.accountingPeriod();
            if (period == null || period.isBlank()) {
                throw BizException.conflict("Accounting period is required");
            }
            String key = target.storeId() + ":" + period;
            if (!checked.add(key)) {
                continue;
            }
            if (period.compareTo(currentPeriod) > 0) {
                throw BizException.conflict("Future accounting period is not open: " + period);
            }
            PeriodPolicy.PeriodState state = policy.inspect(target.storeId(), period);
            if (state == null) {
                throw BizException.conflict("Accounting period is missing: " + period);
            }
            if (state != PeriodPolicy.PeriodState.OPEN && state != PeriodPolicy.PeriodState.REOPENED) {
                throw BizException.conflict("Accounting period is closed: " + period);
            }
            if (state == PeriodPolicy.PeriodState.REOPENED) {
                policy.recordAudit(target.storeId(), period, joinPoint.getSignature().toShortString());
            }
        }
        return joinPoint.proceed();
    }

    private List<PeriodContext.Target> resolveTargets(PeriodGuard guard, ProceedingJoinPoint joinPoint) {
        List<PeriodContext.Target> targets = new ArrayList<>();
        if (!guard.targets().isBlank()) {
            Object value = PARSER.parseExpression(guard.targets()).getValue(context(joinPoint));
            if (value instanceof Iterable<?> iterable) {
                for (Object item : iterable) {
                    if (item instanceof PeriodContext.Target target) {
                        targets.add(target);
                    }
                }
            }
            return targets;
        }
        if (guard.storeId().isBlank() || guard.accountingPeriod().isBlank()) {
            if (guard.storeId().isBlank() && guard.accountingPeriod().isBlank()) {
                return targets;
            }
            Object storeId = guard.storeId().isBlank()
                    ? TenantContext.storeId() : PARSER.parseExpression(guard.storeId()).getValue(context(joinPoint));
            Object period = guard.accountingPeriod().isBlank()
                    ? YearMonth.now().toString()
                    : PARSER.parseExpression(guard.accountingPeriod()).getValue(context(joinPoint));
            if (storeId instanceof Number number && period instanceof String text) {
                targets.add(new PeriodContext.Target(number.longValue(), text));
            }
            return targets;
        }
        Object storeId = PARSER.parseExpression(guard.storeId()).getValue(context(joinPoint));
        Object period = PARSER.parseExpression(guard.accountingPeriod()).getValue(context(joinPoint));
        if (storeId instanceof Number number && period instanceof String text) {
            targets.add(new PeriodContext.Target(number.longValue(), text));
        }
        return targets;
    }

    private StandardEvaluationContext context(ProceedingJoinPoint joinPoint) {
        StandardEvaluationContext context = new StandardEvaluationContext();
        Method method = ((MethodSignature) joinPoint.getSignature()).getMethod();
        String[] names = ((MethodSignature) joinPoint.getSignature()).getParameterNames();
        Object[] args = joinPoint.getArgs();
        if (names != null) {
            for (int i = 0; i < names.length && i < args.length; i++) {
                context.setVariable(names[i], args[i]);
            }
        }
        context.setVariable("method", method);
        return context;
    }
}
