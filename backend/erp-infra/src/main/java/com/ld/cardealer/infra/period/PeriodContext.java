package com.ld.cardealer.infra.period;

import java.util.ArrayList;
import java.util.List;

public final class PeriodContext {

    public record Target(long storeId, String accountingPeriod) {
    }

    private static final ThreadLocal<List<Target>> TARGETS = ThreadLocal.withInitial(ArrayList::new);

    private PeriodContext() {
    }

    public static void add(long storeId, String accountingPeriod) {
        TARGETS.get().add(new Target(storeId, accountingPeriod));
    }

    public static void reset(List<Target> targets) {
        TARGETS.set(new ArrayList<>(targets == null ? List.of() : targets));
    }

    public static List<Target> drain() {
        List<Target> targets = new ArrayList<>(TARGETS.get());
        TARGETS.get().clear();
        return targets;
    }

    public static void clear() {
        TARGETS.remove();
    }
}
