package com.ld.cardealer.common;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class Money {

    private Money() {
    }

    public static String yuan(long cents) {
        return BigDecimal.valueOf(cents, 2).setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }

    public static long requirePositive(long cents, String field) {
        if (cents <= 0) {
            throw BizException.badRequest(field + " must be positive");
        }
        return cents;
    }
}
