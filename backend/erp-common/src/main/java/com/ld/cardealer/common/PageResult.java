package com.ld.cardealer.common;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record PageResult<T>(
        List<T> items,
        long total,
        int page,
        int size,
        Map<String, Object> summary
) {

    public PageResult {
        items = items == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(items));
        summary = summary == null ? null
                : Collections.unmodifiableMap(new LinkedHashMap<>(summary));
    }

    public static <T> PageResult<T> of(List<T> items, long total, int page, int size) {
        return new PageResult<>(items, total, page, size, null);
    }

    public static <T> PageResult<T> of(List<T> items, long total, int page, int size,
                                       Map<String, Object> summary) {
        return new PageResult<>(items, total, page, size, summary);
    }
}
