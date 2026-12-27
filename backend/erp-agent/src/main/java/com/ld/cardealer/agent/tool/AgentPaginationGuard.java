package com.ld.cardealer.agent.tool;

import com.ld.cardealer.common.BizException;

import java.util.Map;

public final class AgentPaginationGuard {

    public static final int DEFAULT_PAGE = 1;
    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 50;

    private AgentPaginationGuard() {
    }

    public record Page(int page, int size) {
        public int offset() {
            return (page - 1) * size;
        }
    }

    public static Page resolve(Map<String, Object> arguments) {
        return resolve(arguments, DEFAULT_PAGE, DEFAULT_SIZE);
    }

    public static Page resolve(Map<String, Object> arguments, Integer defaultPage, Integer defaultSize) {
        int page = positiveOrDefault(value(arguments, "page"), defaultPage == null ? DEFAULT_PAGE : defaultPage);
        int size = positiveOrDefault(value(arguments, "size"), defaultSize == null ? DEFAULT_SIZE : defaultSize);
        if (size > MAX_SIZE) {
            throw BizException.badRequest("size must not exceed " + MAX_SIZE);
        }
        return new Page(page, size);
    }

    public static Page clamp(Map<String, Object> arguments) {
        int page = positiveOrDefault(value(arguments, "page"), DEFAULT_PAGE);
        int size = positiveOrDefault(value(arguments, "size"), DEFAULT_SIZE);
        return new Page(page, Math.min(size, MAX_SIZE));
    }

    private static Object value(Map<String, Object> arguments, String key) {
        return arguments == null ? null : arguments.get(key);
    }

    private static int positiveOrDefault(Object value, int fallback) {
        if (value == null || (value instanceof String text && text.isBlank())) {
            return fallback;
        }
        int parsed;
        if (value instanceof Number number) {
            parsed = number.intValue();
        } else {
            try {
                parsed = Integer.parseInt(String.valueOf(value).trim());
            } catch (NumberFormatException ex) {
                throw BizException.badRequest("Pagination value must be numeric");
            }
        }
        if (parsed < 1) {
            throw BizException.badRequest("Pagination value must be at least 1");
        }
        return parsed;
    }
}
