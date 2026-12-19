package com.ld.cardealer.infra.period;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface PeriodGuard {
    String storeId() default "";

    String accountingPeriod() default "";

    String targets() default "";
}
