package com.ld.cardealer.common;

import java.util.LinkedHashSet;
import java.util.Collections;
import java.util.Set;

public record PageRequest(int page, int size) {

    public static final int DEFAULT_PAGE = 1;
    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    public PageRequest {
        if (page < 1) {
            throw BizException.badRequest("page must be at least 1");
        }
        if (size < 1) {
            throw BizException.badRequest("size must be at least 1");
        }
        if (size > MAX_SIZE) {
            throw BizException.badRequest("size must be between 1 and 100");
        }
    }

    public static PageRequest of(Integer page, Integer size) {
        return new PageRequest(
                page == null ? DEFAULT_PAGE : page,
                size == null ? DEFAULT_SIZE : size
        );
    }

    public long offset() {
        return (long) (page - 1) * size;
    }

    public static Set<String> parseStatuses(String status, Set<String> allowed) {
        if (status == null || status.isBlank()) {
            return Set.of();
        }
        if (allowed == null || allowed.isEmpty()) {
            throw new IllegalArgumentException("allowed statuses must not be empty");
        }
        Set<String> parsed = new LinkedHashSet<>();
        for (String token : status.split(",")) {
            String candidate = token.trim();
            if (candidate.isEmpty()) {
                throw BizException.badRequest("Invalid status: empty value");
            }
            if (!allowed.contains(candidate)) {
                throw BizException.badRequest("Invalid status: " + candidate);
            }
            parsed.add(candidate);
        }
        if (parsed.isEmpty()) {
            throw BizException.badRequest("Invalid status: empty value");
        }
        return Collections.unmodifiableSet(parsed);
    }
}
